package com.pointcloud.controller;

import com.pointcloud.dto.Result;
import com.pointcloud.dto.TaskTypeResponse;
import com.pointcloud.service.UserManagementService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/task-types")
@PreAuthorize("hasRole('ADMIN')")
public class TaskTypeController {

    private final UserManagementService userManagementService;

    public TaskTypeController(UserManagementService userManagementService) {
        this.userManagementService = userManagementService;
    }

    @GetMapping
    public Result<List<TaskTypeResponse>> list() {
        return Result.success(userManagementService.listTaskTypes());
    }
}
