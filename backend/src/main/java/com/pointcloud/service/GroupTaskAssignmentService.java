package com.pointcloud.service;

import com.pointcloud.domain.DatasetStatus;
import com.pointcloud.domain.QualificationStatus;
import com.pointcloud.domain.TaskStatus;
import com.pointcloud.domain.UserRole;
import com.pointcloud.dto.DataPackageGroupTaskResponse;
import com.pointcloud.dto.GroupAssignmentRequest;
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
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class GroupTaskAssignmentService {
    private final DataPackageMapper packageMapper;
    private final DataGroupMapper groupMapper;
    private final DataFrameMapper frameMapper;
    private final AnnotationTaskMapper taskMapper;
    private final AnnotationTaskFrameMapper taskFrameMapper;
    private final TaskAssignmentLogMapper logMapper;
    private final TaskReviewMapper reviewMapper;
    private final UserAccountRepository userRepository;
    private final TaskTypeRepository taskTypeRepository;
    private final UserTaskQualificationRepository qualificationRepository;
    private final OverviewSnapshotCache overviewCache;

    public GroupTaskAssignmentService(DataPackageMapper packageMapper, DataGroupMapper groupMapper, DataFrameMapper frameMapper,
                                      AnnotationTaskMapper taskMapper, AnnotationTaskFrameMapper taskFrameMapper,
                                      TaskAssignmentLogMapper logMapper, UserAccountRepository userRepository,
                                      TaskTypeRepository taskTypeRepository, UserTaskQualificationRepository qualificationRepository, TaskReviewMapper reviewMapper,
                                      OverviewSnapshotCache overviewCache) {
        this.packageMapper = packageMapper; this.groupMapper = groupMapper; this.frameMapper = frameMapper;
        this.taskMapper = taskMapper; this.taskFrameMapper = taskFrameMapper; this.logMapper = logMapper;
        this.userRepository = userRepository; this.taskTypeRepository = taskTypeRepository; this.qualificationRepository = qualificationRepository;
        this.reviewMapper = reviewMapper;
        this.overviewCache = overviewCache;
    }

    @Transactional(readOnly = true)
    public List<DataPackageGroupTaskResponse> listPackageGroups(Long packageId) {
        requireReadyPackage(packageId);
        return groupMapper.selectByPackageIdOrderByGroupName(packageId).stream().map(this::response).collect(Collectors.toList());
    }

    @Transactional
    public DataPackageGroupTaskResponse assignGroup(Long operatorId, Long groupId, GroupAssignmentRequest request) {
        UserAccount operator = requireUser(operatorId);
        if (operator.getRole() != UserRole.ADMIN) throw new IllegalArgumentException("Only administrators can assign tasks");
        DataGroup group = requireGroup(groupId);
        DataPackage dataPackage = requireReadyPackage(group.getPackageId());
        UserAccount assignee = requireUser(request.getAssigneeId());
        if (assignee.getRole() != UserRole.ANNOTATOR || !Boolean.TRUE.equals(assignee.getEnabled())) {
            throw new IllegalArgumentException("Only enabled annotators can be assigned");
        }
        assertQualified(assignee, dataPackage);
        LocalDateTime now = LocalDateTime.now();
        AnnotationTaskRecord task = taskMapper.selectByGroupId(groupId);
        if (task == null) {
            task = new AnnotationTaskRecord();
            task.setGroupId(groupId); task.setAssigneeId(assignee.getId()); task.setStatus(TaskStatus.ASSIGNED);
            task.setSubmittedFrameCount(0); task.setCompletedFrameCount(0);
            task.setCreatedAt(now); task.setAssignedAt(now); task.setUpdatedAt(now);
            taskMapper.insert(task);
            List<DataFrameRecord> frames = frameMapper.selectByGroupIdOrderByFrameName(groupId);
            if (frames.isEmpty()) throw new IllegalArgumentException("Group has no frames");
            for (int index = 0; index < frames.size(); index++) {
                AnnotationTaskFrameRecord frame = new AnnotationTaskFrameRecord();
                frame.setTaskId(task.getId()); frame.setFrameId(frames.get(index).getId()); frame.setOrdinal(index + 1); frame.setStatus("NOT_STARTED");
                taskFrameMapper.insert(frame);
            }
        } else {
            if (task.getStatus() == TaskStatus.COMPLETED || task.getStatus() == TaskStatus.UNDER_REVIEW) throw new IllegalArgumentException("Completed or under-review tasks cannot be reassigned");
            task.setAssigneeId(assignee.getId()); task.setStatus(TaskStatus.ASSIGNED); task.setAssignedAt(now); task.setUpdatedAt(now);
            task.setSubmittedFrameCount(0); task.setCompletedFrameCount(0);
            taskMapper.updateById(task);
            taskFrameMapper.update(null, new LambdaUpdateWrapper<AnnotationTaskFrameRecord>()
                    .eq(AnnotationTaskFrameRecord::getTaskId, task.getId())
                    .set(AnnotationTaskFrameRecord::getStatus, "NOT_STARTED")
                    .set(AnnotationTaskFrameRecord::getCurrentSubmissionFrameId, null)
                    .set(AnnotationTaskFrameRecord::getSubmittedAt, null)
                    .set(AnnotationTaskFrameRecord::getCompletedAt, null));
        }
        TaskAssignmentLogRecord log = new TaskAssignmentLogRecord();
        log.setTaskId(task.getId()); log.setAssigneeId(assignee.getId()); log.setOperatorId(operator.getId()); log.setCreatedAt(now);
        logMapper.insert(log);
        overviewCache.invalidateAfterCommit();
        return response(group);
    }

    private DataPackageGroupTaskResponse response(DataGroup group) {
        AnnotationTaskRecord task = taskMapper.selectByGroupId(group.getId());
        if (task == null) return new DataPackageGroupTaskResponse(group.getId(), group.getGroupName(), group.getFrameCount(), null, null, null, null, null, null, 0, 0, null);
        UserAccount assignee = task.getAssigneeId() == null ? null : requireUser(task.getAssigneeId());
        int submitted = task.getSubmittedFrameCount() == null ? 0 : task.getSubmittedFrameCount();
        int completed = task.getCompletedFrameCount() == null ? 0 : task.getCompletedFrameCount();
        return new DataPackageGroupTaskResponse(group.getId(), group.getGroupName(), group.getFrameCount(), task.getId(), task.getStatus(),
                task.getAssigneeId(), assignee == null ? null : assignee.getDisplayName(), task.getCreatedAt(), task.getAssignedAt(), submitted, completed, reviewMapper.selectLatestCommentByTaskId(task.getId()));
    }

    private void assertQualified(UserAccount assignee, DataPackage dataPackage) {
        TaskType taskType = taskTypeRepository.findById(dataPackage.getTaskTypeId()).orElseThrow(() -> new IllegalArgumentException("Task type not found"));
        UserTaskQualification qualification = qualificationRepository.findByUserIdAndTaskTypeId(assignee.getId(), taskType.getId()).orElse(null);
        if (qualification == null || qualification.getStatus() != QualificationStatus.QUALIFIED) throw new IllegalArgumentException("Annotator is not qualified");
    }

    private DataPackage requireReadyPackage(Long packageId) {
        DataPackage dataPackage = packageMapper.selectById(packageId);
        if (dataPackage == null || dataPackage.getStatus() != DatasetStatus.READY) throw new IllegalArgumentException("Dataset is not ready");
        return dataPackage;
    }

    private DataGroup requireGroup(Long groupId) {
        DataGroup group = groupMapper.selectById(groupId);
        if (group == null) throw new IllegalArgumentException("Data group not found");
        return group;
    }

    private UserAccount requireUser(Long userId) {
        return userRepository.findById(userId).orElseThrow(() -> new IllegalArgumentException("User not found"));
    }
}
