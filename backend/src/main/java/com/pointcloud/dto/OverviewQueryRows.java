package com.pointcloud.dto;
import lombok.Data;
import java.time.LocalDateTime;
public final class OverviewQueryRows {
    private OverviewQueryRows() { }
    @Data public static class Global { private long packageCount; private long groupCount; private long totalFrameCount; private long completedFrameCount; private long pendingReviewFrameCount; private long rejectedFrameCount; }
    @Data public static class PackageRisk { private Long packageId; private String packageName; private long totalFrameCount; private long pendingWorkFrameCount; private long submittedFrameCount; private long completedFrameCount; private long pendingReviewGroupCount; private long underReviewGroupCount; }
    @Data public static class Person { private Long userId; private String displayName; private String username; private long completedFrameCount; private long approvedGroupCount; private long pendingWorkFrameCount; private long rejectedGroupCount; }
    @Data public static class Training { private long qualifiedCount; private long pendingCount; }
    @Data public static class Activity { private LocalDateTime occurredAt; private String action; private String packageName; private String groupName; private String displayName; private String comment; }
}
