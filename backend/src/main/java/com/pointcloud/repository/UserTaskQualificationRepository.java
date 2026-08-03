package com.pointcloud.repository;

import com.pointcloud.entity.UserTaskQualification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserTaskQualificationRepository extends JpaRepository<UserTaskQualification, Long> {
    Optional<UserTaskQualification> findByUserIdAndTaskTypeId(Long userId, Long taskTypeId);
}
