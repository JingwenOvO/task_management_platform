package com.pointcloud.controller;

import com.pointcloud.domain.QualificationStatus;
import com.pointcloud.dto.QualificationUpdateRequest;
import com.pointcloud.dto.Result;
import com.pointcloud.dto.UserSummary;
import com.pointcloud.dto.PageRequest;
import com.pointcloud.dto.PageResponse;
import com.pointcloud.service.UserManagementService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {

    private final UserManagementService userManagementService;

    public UserController(UserManagementService userManagementService) {
        this.userManagementService = userManagementService;
    }

    @GetMapping
    public Result<PageResponse<UserSummary>> list(@RequestParam(required = false) String taskTypeCode,
                                          @RequestParam(required = false) QualificationStatus status, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer pageSize) {
        return Result.success(PageRequest.slice(userManagementService.listUsers(taskTypeCode, status), page, pageSize));
    }

    @PatchMapping("/{userId}/qualifications/{taskTypeCode}")
    public Result<UserSummary> updateQualification(@PathVariable Long userId,
                                                    @PathVariable String taskTypeCode,
                                                    @Valid @RequestBody QualificationUpdateRequest request,
                                                    Authentication authentication) {
        return Result.success(userManagementService.updateQualification((Long) authentication.getPrincipal(),
                userId, taskTypeCode, request.getStatus()));
    }
}
