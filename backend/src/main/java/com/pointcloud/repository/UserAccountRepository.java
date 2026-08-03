package com.pointcloud.repository;

import com.pointcloud.domain.UserRole;
import com.pointcloud.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    Optional<UserAccount> findByUsername(String username);
    boolean existsByUsername(String username);
    long countByRole(UserRole role);
    List<UserAccount> findAllByOrderByIdAsc();
}
