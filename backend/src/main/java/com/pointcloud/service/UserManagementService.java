package com.pointcloud.service;

import com.pointcloud.domain.QualificationStatus;
import com.pointcloud.domain.UserRole;
import com.pointcloud.dto.RegisterRequest;
import com.pointcloud.dto.TaskTypeResponse;
import com.pointcloud.dto.UserSummary;
import com.pointcloud.entity.TaskType;
import com.pointcloud.entity.UserAccount;
import com.pointcloud.entity.UserTaskQualification;
import com.pointcloud.repository.TaskTypeRepository;
import com.pointcloud.repository.UserAccountRepository;
import com.pointcloud.repository.UserTaskQualificationRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class UserManagementService {

    public static final String POINT_CLOUD_POSE = "POINT_CLOUD_POSE";

    private final UserAccountRepository userRepository;
    private final TaskTypeRepository taskTypeRepository;
    private final UserTaskQualificationRepository qualificationRepository;
    private final PasswordEncoder passwordEncoder;
    private final OverviewSnapshotCache overviewCache;

    public UserManagementService(UserAccountRepository userRepository,
                                 TaskTypeRepository taskTypeRepository,
                                 UserTaskQualificationRepository qualificationRepository,
                                 PasswordEncoder passwordEncoder, OverviewSnapshotCache overviewCache) {
        this.userRepository = userRepository;
        this.taskTypeRepository = taskTypeRepository;
        this.qualificationRepository = qualificationRepository;
        this.passwordEncoder = passwordEncoder;
        this.overviewCache = overviewCache;
    }

    @Transactional
    public UserSummary register(RegisterRequest request) {
        String username = request.getUsername().trim();
        if (userRepository.existsByUsername(username)) {
            throw new IllegalArgumentException("用户名已存在");
        }

        UserAccount user = new UserAccount();
        user.setUsername(username);
        user.setDisplayName(request.getDisplayName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setRole(UserRole.ANNOTATOR);
        user.setEnabled(true);
        userRepository.save(user);

        List<UserTaskQualification> qualifications = new ArrayList<>();
        for (TaskType taskType : taskTypeRepository.findAllByEnabledTrueOrderByIdAsc()) {
            UserTaskQualification qualification = new UserTaskQualification();
            qualification.setUser(user);
            qualification.setTaskType(taskType);
            qualification.setStatus(QualificationStatus.PENDING);
            qualifications.add(qualification);
        }
        qualificationRepository.saveAll(qualifications);
        overviewCache.invalidateAfterCommit();
        return toSummary(user, getTaskType(POINT_CLOUD_POSE));
    }

    @Transactional(readOnly = true)
    public List<UserSummary> listUsers(String taskTypeCode, QualificationStatus status) {
        TaskType taskType = getTaskType(normalizeTaskTypeCode(taskTypeCode));
        List<UserSummary> result = new ArrayList<>();
        for (UserAccount user : userRepository.findAllByOrderByIdAsc()) {
            UserSummary summary = toSummary(user, taskType);
            if (status == null || status == summary.getQualificationStatus()) {
                result.add(summary);
            }
        }
        return result;
    }

    @Transactional
    public UserSummary updateQualification(Long operatorId, Long targetUserId, String taskTypeCode,
                                           QualificationStatus status) {
        UserAccount operator = getUser(operatorId);
        if (operator.getRole() != UserRole.ADMIN) {
            throw new IllegalArgumentException("只有管理员可以变更培训资格");
        }
        UserAccount target = getUser(targetUserId);
        if (target.getRole() != UserRole.ANNOTATOR) {
            throw new IllegalArgumentException("只能变更标注员的培训资格");
        }
        TaskType taskType = getTaskType(normalizeTaskTypeCode(taskTypeCode));
        UserTaskQualification qualification = qualificationRepository
                .findByUserIdAndTaskTypeId(target.getId(), taskType.getId())
                .orElseGet(() -> {
                    UserTaskQualification value = new UserTaskQualification();
                    value.setUser(target);
                    value.setTaskType(taskType);
                    value.setStatus(QualificationStatus.PENDING);
                    return value;
                });
        qualification.setStatus(status);
        if (status == QualificationStatus.QUALIFIED) {
            qualification.setQualifiedAt(LocalDateTime.now());
            qualification.setQualifiedBy(operator);
        } else {
            qualification.setQualifiedAt(null);
            qualification.setQualifiedBy(null);
        }
        qualificationRepository.save(qualification);
        overviewCache.invalidateAfterCommit();
        return toSummary(target, taskType);
    }

    @Transactional(readOnly = true)
    public UserSummary getUserSummary(Long userId, String taskTypeCode) {
        return toSummary(getUser(userId), getTaskType(normalizeTaskTypeCode(taskTypeCode)));
    }

    @Transactional(readOnly = true)
    public List<TaskTypeResponse> listTaskTypes() {
        List<TaskTypeResponse> result = new ArrayList<>();
        for (TaskType taskType : taskTypeRepository.findAllByEnabledTrueOrderByIdAsc()) {
            result.add(new TaskTypeResponse(taskType.getId(), taskType.getCode(), taskType.getName()));
        }
        return result;
    }

    public UserAccount getUser(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("用户不存在"));
    }

    private TaskType getTaskType(String code) {
        return taskTypeRepository.findByCodeAndEnabledTrue(code)
                .orElseThrow(() -> new IllegalArgumentException("任务类型不存在或已停用"));
    }

    private String normalizeTaskTypeCode(String taskTypeCode) {
        if (taskTypeCode == null || taskTypeCode.trim().isEmpty()) {
            return POINT_CLOUD_POSE;
        }
        return taskTypeCode.trim().toUpperCase();
    }

    private UserSummary toSummary(UserAccount user, TaskType taskType) {
        UserTaskQualification qualification = qualificationRepository
                .findByUserIdAndTaskTypeId(user.getId(), taskType.getId()).orElse(null);
        return new UserSummary(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole(),
                user.getEnabled(), taskType.getCode(),
                qualification == null ? QualificationStatus.PENDING : qualification.getStatus(),
                qualification == null ? null : qualification.getQualifiedAt(), user.getCreatedAt());
    }
}
