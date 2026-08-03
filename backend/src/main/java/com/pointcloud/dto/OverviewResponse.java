package com.pointcloud.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

@Data @AllArgsConstructor
public class OverviewResponse {
    private Global global;
    private List<PackageRisk> packages;
    private List<PersonRank> personnel;
    private Training training;
    private Audit audit;
    private List<Activity> activities;
    @Data @AllArgsConstructor public static class Global { private long packageCount; private long groupCount; private long totalFrameCount; private long completedFrameCount; private long pendingWorkFrameCount; private long pendingReviewFrameCount; private long rejectedFrameCount; }
    @Data @AllArgsConstructor public static class PackageRisk { private Long packageId; private String packageName; private long totalFrameCount; private long pendingWorkFrameCount; private long submittedFrameCount; private long completedFrameCount; private long pendingReviewGroupCount; private long underReviewGroupCount; }
    @Data @AllArgsConstructor public static class PersonRank { private Long userId; private String displayName; private String username; private long completedFrameCount; private long approvedGroupCount; private long pendingWorkFrameCount; private long rejectedGroupCount; private Long approvalRate; }
    @Data @AllArgsConstructor public static class Training { private long qualifiedCount; private long pendingCount; private List<Person> pendingUsers; }
    @Data @AllArgsConstructor public static class Audit { private long pendingReviewGroupCount; private long underReviewGroupCount; }
    @Data @AllArgsConstructor public static class Person { private Long userId; private String displayName; private String username; }
    @Data @AllArgsConstructor public static class Activity { private LocalDateTime occurredAt; private String action; private String packageName; private String groupName; private String displayName; private String comment; }
}
