package com.pointcloud.dto;

import com.pointcloud.domain.QualificationStatus;
import com.pointcloud.domain.UserRole;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class UserSummary {
    private Long id;
    private String username;
    private String displayName;
    private UserRole role;
    private Boolean enabled;
    private String taskTypeCode;
    private QualificationStatus qualificationStatus;
    private LocalDateTime qualifiedAt;
    private LocalDateTime createdAt;
}
