package com.pointcloud.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pointcloud.domain.DatasetStatus;
import com.pointcloud.domain.QualificationStatus;
import com.pointcloud.domain.TaskStatus;
import com.pointcloud.domain.UserRole;
import com.pointcloud.dto.BatchAssignmentRequest;
import com.pointcloud.dto.DataPackageTaskResponse;
import com.pointcloud.entity.AnnotationTaskFrameRecord;
import com.pointcloud.entity.AnnotationTaskRecord;
import com.pointcloud.entity.DataFrameRecord;
import com.pointcloud.entity.DataGroup;
import com.pointcloud.entity.DataPackage;
import com.pointcloud.entity.TaskAssignmentLogRecord;
import com.pointcloud.entity.TaskType;
import com.pointcloud.entity.UserAccount;
import com.pointcloud.entity.UserTaskQualification;
import com.pointcloud.mapper.AnnotationTaskFrameMapper;
import com.pointcloud.mapper.AnnotationTaskMapper;
import com.pointcloud.mapper.DataFrameMapper;
import com.pointcloud.mapper.DataGroupMapper;
import com.pointcloud.mapper.DataPackageMapper;
import com.pointcloud.mapper.TaskAssignmentLogMapper;
import com.pointcloud.mapper.TaskReviewMapper;
import com.pointcloud.repository.TaskTypeRepository;
import com.pointcloud.repository.UserAccountRepository;
import com.pointcloud.repository.UserTaskQualificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Collectors;

/** 基于 group_id 的 MyBatis-Plus 任务创建与分配。 */
@Service
public class DataPackageTaskService {

    private final DataPackageMapper packageMapper;
    private final DataGroupMapper groupMapper;
    private final DataFrameMapper frameMapper;
    private final AnnotationTaskMapper taskMapper;
    private final AnnotationTaskFrameMapper taskFrameMapper;
    private final TaskAssignmentLogMapper assignmentLogMapper;
    private final UserAccountRepository userRepository;
    private final TaskTypeRepository taskTypeRepository;
    private final UserTaskQualificationRepository qualificationRepository;
    private final TaskReviewMapper reviewMapper;

    public DataPackageTaskService(DataPackageMapper packageMapper, DataGroupMapper groupMapper, DataFrameMapper frameMapper,
                                  AnnotationTaskMapper taskMapper, AnnotationTaskFrameMapper taskFrameMapper,
                                  TaskAssignmentLogMapper assignmentLogMapper, UserAccountRepository userRepository,
                                  TaskTypeRepository taskTypeRepository, UserTaskQualificationRepository qualificationRepository, TaskReviewMapper reviewMapper) {
        this.packageMapper = packageMapper; this.groupMapper = groupMapper; this.frameMapper = frameMapper;
        this.taskMapper = taskMapper; this.taskFrameMapper = taskFrameMapper; this.assignmentLogMapper = assignmentLogMapper;
        this.userRepository = userRepository; this.taskTypeRepository = taskTypeRepository; this.qualificationRepository = qualificationRepository;
        this.reviewMapper = reviewMapper;
    }

    @Transactional
    public List<DataPackageTaskResponse> initializeGroupTasks(Long packageId) {
        DataPackage dataPackage = requirePackage(packageId);
        if (dataPackage.getStatus() != DatasetStatus.READY) throw new IllegalArgumentException("只有解析完成的数据包可以创建任务");
        for (DataGroup group : groupMapper.selectByPackageIdOrderByGroupName(packageId)) {
            if (taskMapper.selectCount(new LambdaQueryWrapper<AnnotationTaskRecord>().eq(AnnotationTaskRecord::getGroupId, group.getId())) == 0) {
                createTask(dataPackage, group);
            }
        }
        return listPackageTasks(packageId, null);
    }

    @Transactional(readOnly = true)
    public List<DataPackageTaskResponse> listPackageTasks(Long packageId, TaskStatus status) {
        requirePackage(packageId);
        return taskMapper.selectByPackageId(packageId).stream()
                .filter(item -> status == null || item.getStatus() == status)
                .map(this::toResponse).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<DataPackageTaskResponse> listMyTasks(Long userId, TaskStatus status) {
        return taskMapper.selectByAssigneeId(userId).stream()
                .filter(item -> status == null || item.getStatus() == status)
                .map(this::toResponse).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public AnnotationTaskRecord getTaskRecord(Long taskId) {
        AnnotationTaskRecord task = taskMapper.selectById(taskId);
        if (task == null) throw new IllegalArgumentException("任务不存在");
        return task;
    }

    @Transactional
    public List<DataPackageTaskResponse> assignBatch(Long operatorId, BatchAssignmentRequest request) {
        UserAccount operator = requireUser(operatorId);
        if (operator.getRole() != UserRole.ADMIN) throw new IllegalArgumentException("只有管理员可以分配任务");
        List<Long> taskIds = distinctIds(request.getTaskIds(), "任务");
        List<AnnotationTaskRecord> tasks = taskIds.stream().map(taskMapper::selectById).collect(Collectors.toList());
        if (tasks.contains(null)) throw new IllegalArgumentException("存在不存在的任务");
        List<UserAccount> assignees = distinctIds(request.getAssigneeIds(), "标注员").stream().map(this::requireUser).collect(Collectors.toList());
        for (UserAccount assignee : assignees) {
            if (assignee.getRole() != UserRole.ANNOTATOR || !Boolean.TRUE.equals(assignee.getEnabled())) {
                throw new IllegalArgumentException("只能向启用状态的标注员分配任务");
            }
        }
        LocalDateTime now = LocalDateTime.now();
        for (int index = 0; index < tasks.size(); index++) {
            AnnotationTaskRecord task = tasks.get(index);
            if (task.getStatus() == TaskStatus.PENDING_REVIEW || task.getStatus() == TaskStatus.COMPLETED) {
                throw new IllegalArgumentException("任务 " + task.getId() + " 当前不可重新分配");
            }
            UserAccount assignee = assignees.get(index % assignees.size());
            assertQualified(assignee, task);
            TaskAssignmentLogRecord log = new TaskAssignmentLogRecord();
            log.setTaskId(task.getId()); log.setAssigneeId(assignee.getId());
            log.setOperatorId(operator.getId()); log.setCreatedAt(now);
            assignmentLogMapper.insert(log);
            task.setAssigneeId(assignee.getId()); task.setStatus(TaskStatus.ASSIGNED); task.setAssignedAt(now); task.setUpdatedAt(now);
            taskMapper.updateById(task);
        }
        return tasks.stream().map(this::toResponse).collect(Collectors.toList());
    }

    private void createTask(DataPackage dataPackage, DataGroup group) {
        List<DataFrameRecord> frames = frameMapper.selectByGroupIdOrderByFrameName(group.getId());
        if (frames.isEmpty()) throw new IllegalArgumentException("数据组 " + group.getGroupName() + " 没有可分配的点云帧");
        LocalDateTime now = LocalDateTime.now();
        AnnotationTaskRecord task = new AnnotationTaskRecord();
        task.setGroupId(group.getId());
        task.setStatus(TaskStatus.ASSIGNED); task.setCreatedAt(now); task.setUpdatedAt(now); taskMapper.insert(task);
        for (int index = 0; index < frames.size(); index++) {
            AnnotationTaskFrameRecord taskFrame = new AnnotationTaskFrameRecord();
            taskFrame.setTaskId(task.getId()); taskFrame.setFrameId(frames.get(index).getId()); taskFrame.setOrdinal(index + 1);
            taskFrame.setStatus("NOT_STARTED"); taskFrameMapper.insert(taskFrame);
        }
    }

    private void assertQualified(UserAccount assignee, AnnotationTaskRecord task) {
        DataGroup group = groupMapper.selectById(task.getGroupId());
        DataPackage dataPackage = requirePackage(group.getPackageId());
        TaskType taskType = taskTypeRepository.findById(dataPackage.getTaskTypeId())
                .orElseThrow(() -> new IllegalStateException("任务类型不存在"));
        UserTaskQualification qualification = qualificationRepository.findByUserIdAndTaskTypeId(assignee.getId(), taskType.getId()).orElse(null);
        if (qualification == null || qualification.getStatus() != QualificationStatus.QUALIFIED) {
            throw new IllegalArgumentException("标注员 " + assignee.getDisplayName() + " 未完成 " + taskType.getName() + " 培训");
        }
    }

    private DataPackageTaskResponse toResponse(AnnotationTaskRecord task) {
        DataGroup group = groupMapper.selectById(task.getGroupId());
        DataPackage dataPackage = requirePackage(group.getPackageId());
        UserAccount assignee = task.getAssigneeId() == null ? null : requireUser(task.getAssigneeId());
        List<AnnotationTaskFrameRecord> frames = taskFrameMapper.selectByTaskId(task.getId());
        int submitted = (int) frames.stream().filter(frame -> "PENDING_REVIEW".equals(frame.getStatus()) || "COMPLETED".equals(frame.getStatus())).count();
        int completed = (int) frames.stream().filter(frame -> "COMPLETED".equals(frame.getStatus())).count();
        return new DataPackageTaskResponse(task.getId(), dataPackage.getPackageName(), dataPackage.getId(), dataPackage.getPackageName(),
                group.getId(), group.getGroupName(), group.getFrameCount(), task.getStatus(),
                assignee == null ? null : assignee.getId(), assignee == null ? null : assignee.getDisplayName(), task.getAssignedAt(), submitted, completed, reviewMapper.selectLatestCommentByTaskId(task.getId()));
    }

    private DataPackage requirePackage(Long id) {
        DataPackage item = packageMapper.selectById(id);
        if (item == null) throw new IllegalArgumentException("数据包不存在");
        return item;
    }

    private UserAccount requireUser(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("用户不存在"));
    }

    private List<Long> distinctIds(List<Long> ids, String label) {
        if (ids == null || ids.isEmpty()) throw new IllegalArgumentException(label + "不能为空");
        LinkedHashSet<Long> values = new LinkedHashSet<>();
        for (Long id : ids) { if (id == null || id <= 0) throw new IllegalArgumentException(label + "编号不合法"); values.add(id); }
        return new ArrayList<>(values);
    }
}
