package com.pointcloud.entity;

import com.pointcloud.domain.QualificationStatus;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "user_task_qualifications", uniqueConstraints = {
        @UniqueConstraint(name = "uk_user_task_qualification", columnNames = {"user_id", "task_type_id"})
})
@Getter
@Setter
@NoArgsConstructor
public class UserTaskQualification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_type_id", nullable = false)
    private TaskType taskType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private QualificationStatus status;

    @Column(name = "qualified_at")
    private LocalDateTime qualifiedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "qualified_by")
    private UserAccount qualifiedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void createTimestamp() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void updateTimestamp() {
        updatedAt = LocalDateTime.now();
    }
}
