package com.pointcloud.repository;

import com.pointcloud.entity.TaskType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TaskTypeRepository extends JpaRepository<TaskType, Long> {
    Optional<TaskType> findByCodeAndEnabledTrue(String code);
    List<TaskType> findAllByEnabledTrueOrderByIdAsc();
}
