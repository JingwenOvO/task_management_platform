package com.pointcloud.service;

import com.pointcloud.entity.AnnotationTaskFrameRecord;
import com.pointcloud.entity.AnnotationTaskRecord;
import com.pointcloud.mapper.AnnotationTaskFrameMapper;
import com.pointcloud.mapper.AnnotationTaskMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** Maintains rebuildable group-task progress counters from current frame states. */
@Service
public class TaskProgressService {
    private final AnnotationTaskMapper taskMapper;
    private final AnnotationTaskFrameMapper taskFrameMapper;

    public TaskProgressService(AnnotationTaskMapper taskMapper, AnnotationTaskFrameMapper taskFrameMapper) {
        this.taskMapper = taskMapper;
        this.taskFrameMapper = taskFrameMapper;
    }

    @Transactional
    public TaskProgress recalculate(Long taskId) {
        AnnotationTaskRecord task = taskMapper.selectById(taskId);
        if (task == null) throw new IllegalArgumentException("任务不存在");
        List<AnnotationTaskFrameRecord> frames = taskFrameMapper.selectByTaskId(taskId);
        int submitted = (int) frames.stream()
                .filter(frame -> "PENDING_REVIEW".equals(frame.getStatus()) || "COMPLETED".equals(frame.getStatus()))
                .count();
        int completed = (int) frames.stream().filter(frame -> "COMPLETED".equals(frame.getStatus())).count();
        task.setSubmittedFrameCount(submitted);
        task.setCompletedFrameCount(completed);
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        return new TaskProgress(submitted, completed);
    }

    public static class TaskProgress {
        private final int submittedFrameCount;
        private final int completedFrameCount;

        public TaskProgress(int submittedFrameCount, int completedFrameCount) {
            this.submittedFrameCount = submittedFrameCount;
            this.completedFrameCount = completedFrameCount;
        }

        public int getSubmittedFrameCount() { return submittedFrameCount; }
        public int getCompletedFrameCount() { return completedFrameCount; }
    }
}
