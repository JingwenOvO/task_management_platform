package com.pointcloud.service;

import com.pointcloud.domain.SubmissionStatus;
import com.pointcloud.domain.TaskStatus;
import com.pointcloud.dto.ReviewRequest;
import com.pointcloud.dto.ReviewTaskResponse;
import com.pointcloud.entity.AnnotationTaskFrameRecord;
import com.pointcloud.entity.AnnotationTaskRecord;
import com.pointcloud.entity.DataGroup;
import com.pointcloud.entity.DataPackage;
import com.pointcloud.entity.TaskReviewRecord;
import com.pointcloud.entity.TaskSubmissionFrameRecord;
import com.pointcloud.entity.TaskSubmissionRecord;
import com.pointcloud.entity.UserAccount;
import com.pointcloud.mapper.AnnotationTaskFrameMapper;
import com.pointcloud.mapper.AnnotationTaskMapper;
import com.pointcloud.mapper.DataGroupMapper;
import com.pointcloud.mapper.DataPackageMapper;
import com.pointcloud.mapper.TaskReviewMapper;
import com.pointcloud.mapper.TaskSubmissionFrameMapper;
import com.pointcloud.mapper.TaskSubmissionMapper;
import com.pointcloud.repository.UserAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class TaskReviewService {
    private final TaskSubmissionMapper submissionMapper;
    private final TaskSubmissionFrameMapper submissionFrameMapper;
    private final TaskReviewMapper reviewMapper;
    private final AnnotationTaskMapper taskMapper;
    private final AnnotationTaskFrameMapper taskFrameMapper;
    private final DataGroupMapper groupMapper;
    private final DataPackageMapper packageMapper;
    private final UserAccountRepository users;
    private final DataPackageTaskDownloadService downloadService;
    private final TaskProgressService taskProgressService;
    private final OverviewSnapshotCache overviewCache;

    public TaskReviewService(TaskSubmissionMapper submissionMapper, TaskSubmissionFrameMapper submissionFrameMapper, TaskReviewMapper reviewMapper,
                             AnnotationTaskMapper taskMapper, AnnotationTaskFrameMapper taskFrameMapper, DataGroupMapper groupMapper,
                             DataPackageMapper packageMapper, UserAccountRepository users, DataPackageTaskDownloadService downloadService,
                             TaskProgressService taskProgressService, OverviewSnapshotCache overviewCache) {
        this.submissionMapper = submissionMapper; this.submissionFrameMapper = submissionFrameMapper; this.reviewMapper = reviewMapper;
        this.taskMapper = taskMapper; this.taskFrameMapper = taskFrameMapper; this.groupMapper = groupMapper; this.packageMapper = packageMapper;
        this.users = users; this.downloadService = downloadService;
        this.taskProgressService = taskProgressService;
        this.overviewCache = overviewCache;
    }

    @Transactional(readOnly = true)
    public List<ReviewTaskResponse> pending() {
        List<ReviewTaskResponse> result = new ArrayList<ReviewTaskResponse>();
        for (AnnotationTaskRecord task : taskMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AnnotationTaskRecord>()
                .in(AnnotationTaskRecord::getStatus, TaskStatus.PENDING_REVIEW, TaskStatus.UNDER_REVIEW))) result.add(toResponse(task));
        return result;
    }

    @Transactional
    public void startReviewAndDownload(Long taskId, HttpServletResponse response) throws IOException {
        AnnotationTaskRecord task = requireTask(taskId);
        if (task.getStatus() != TaskStatus.PENDING_REVIEW && task.getStatus() != TaskStatus.UNDER_REVIEW) throw new IllegalArgumentException("只有待审核或审核中任务可以下载结果");
        if (task.getStatus() == TaskStatus.PENDING_REVIEW) {
            task.setStatus(TaskStatus.UNDER_REVIEW); task.setUpdatedAt(LocalDateTime.now()); taskMapper.updateById(task);
            overviewCache.invalidateAfterCommit();
        }
        downloadService.downloadSubmissionResults(taskId, response);
    }

    @Transactional
    public ReviewTaskResponse cancel(Long taskId) {
        AnnotationTaskRecord task = requireTask(taskId);
        if (task.getStatus() != TaskStatus.UNDER_REVIEW) throw new IllegalArgumentException("当前任务不在审核中");
        task.setStatus(TaskStatus.PENDING_REVIEW); task.setUpdatedAt(LocalDateTime.now()); taskMapper.updateById(task);
        overviewCache.invalidateAfterCommit();
        return toResponse(task);
    }

    @Transactional
    public ReviewTaskResponse approve(Long reviewerId, Long taskId) { return decide(reviewerId, taskId, SubmissionStatus.APPROVED, null); }

    @Transactional
    public ReviewTaskResponse reject(Long reviewerId, Long taskId, ReviewRequest request) {
        if (request == null || request.getComment() == null || request.getComment().trim().isEmpty()) throw new IllegalArgumentException("驳回原因不能为空");
        return decide(reviewerId, taskId, SubmissionStatus.REJECTED, request.getComment().trim());
    }

    private ReviewTaskResponse decide(Long reviewerId, Long taskId, SubmissionStatus decision, String comment) {
        users.findById(reviewerId).orElseThrow(() -> new IllegalArgumentException("审核人不存在"));
        AnnotationTaskRecord task = requireTask(taskId);
        if (task.getStatus() != TaskStatus.UNDER_REVIEW) throw new IllegalArgumentException("任务必须处于审核中");
        List<AnnotationTaskFrameRecord> frames = taskFrameMapper.selectByTaskId(taskId);
        if (frames.isEmpty()) throw new IllegalArgumentException("任务没有帧");
        LocalDateTime now = LocalDateTime.now();
        Long reviewSubmissionId = null;
        for (AnnotationTaskFrameRecord frame : frames) {
            if (frame.getCurrentSubmissionFrameId() != null) {
                TaskSubmissionFrameRecord current = submissionFrameMapper.selectById(frame.getCurrentSubmissionFrameId());
                if (current != null) {
                    current.setReviewStatus(decision); current.setReviewedBy(reviewerId); current.setReviewedAt(now); current.setReviewComment(comment); current.setUpdatedAt(now);
                    submissionFrameMapper.updateById(current); reviewSubmissionId = current.getSubmissionId();
                }
            }
            frame.setStatus(decision == SubmissionStatus.APPROVED ? "COMPLETED" : "REJECTED");
            frame.setCompletedAt(decision == SubmissionStatus.APPROVED ? now : null); taskFrameMapper.updateById(frame);
        }
        if (reviewSubmissionId != null) {
            TaskReviewRecord review = new TaskReviewRecord(); review.setSubmissionId(reviewSubmissionId); review.setReviewerId(reviewerId);
            review.setDecision(decision); review.setComment(comment); review.setReviewedAt(now); reviewMapper.insert(review);
        }
        task.setStatus(decision == SubmissionStatus.APPROVED ? TaskStatus.COMPLETED : TaskStatus.REJECTED); task.setUpdatedAt(now); taskMapper.updateById(task);
        taskProgressService.recalculate(taskId);
        overviewCache.invalidateAfterCommit();
        return toResponse(task);
    }

    private ReviewTaskResponse toResponse(AnnotationTaskRecord task) {
        DataGroup group = groupMapper.selectById(task.getGroupId()); DataPackage pkg = packageMapper.selectById(group.getPackageId());
        TaskSubmissionRecord submission = latestSubmission(task.getId());
        UserAccount submitter = submission == null ? null : users.findById(submission.getSubmittedBy()).orElse(null);
        return new ReviewTaskResponse(submission == null ? null : submission.getId(), task.getId(), String.valueOf(task.getId()), pkg.getPackageName(), group.getGroupName(),
                submitter == null ? null : submitter.getDisplayName(), submission == null ? null : submission.getVersion(), submission == null ? null : submission.getSubmittedAt(), task.getStatus());
    }

    private TaskSubmissionRecord latestSubmission(Long taskId) {
        List<TaskSubmissionRecord> values = submissionMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<TaskSubmissionRecord>().eq(TaskSubmissionRecord::getTaskId, taskId).orderByDesc(TaskSubmissionRecord::getVersion).last("LIMIT 1"));
        return values.isEmpty() ? null : values.get(0);
    }
    private AnnotationTaskRecord requireTask(Long taskId) { AnnotationTaskRecord task = taskMapper.selectById(taskId); if (task == null) throw new IllegalArgumentException("任务不存在"); return task; }
}
