package com.pointcloud.controller;

import com.pointcloud.domain.TaskStatus;
import com.pointcloud.dto.BatchAssignmentRequest;
import com.pointcloud.dto.DataPackageGroupTaskResponse;
import com.pointcloud.dto.DataPackageTaskResponse;
import com.pointcloud.dto.GroupAssignmentRequest;
import com.pointcloud.dto.Result;
import com.pointcloud.dto.PageRequest;
import com.pointcloud.dto.PageResponse;
import com.pointcloud.service.DataPackageTaskService;
import com.pointcloud.service.GroupTaskAssignmentService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;

@RestController
@PreAuthorize("hasRole('ADMIN')")
public class AnnotationTaskController {

    private final DataPackageTaskService taskService;
    private final GroupTaskAssignmentService groupTaskAssignmentService;

    public AnnotationTaskController(DataPackageTaskService taskService, GroupTaskAssignmentService groupTaskAssignmentService) {
        this.taskService = taskService;
        this.groupTaskAssignmentService = groupTaskAssignmentService;
    }

    @PostMapping("/data-packages/{packageId}/tasks")
    public Result<List<DataPackageTaskResponse>> initialize(@PathVariable Long packageId) {
        return Result.success(taskService.initializeGroupTasks(packageId));
    }

    @GetMapping("/data-packages/{packageId}/tasks")
    public Result<List<DataPackageTaskResponse>> list(@PathVariable Long packageId,
                                                       @RequestParam(required = false) TaskStatus status) {
        return Result.success(taskService.listPackageTasks(packageId, status));
    }

    @GetMapping("/data-packages/{packageId}/task-groups")
    public Result<PageResponse<DataPackageGroupTaskResponse>> listTaskGroups(@PathVariable Long packageId, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer pageSize) {
        return Result.success(PageRequest.slice(groupTaskAssignmentService.listPackageGroups(packageId), page, pageSize));
    }

    @PutMapping("/data-groups/{groupId}/assignment")
    public Result<DataPackageGroupTaskResponse> assignGroup(@PathVariable Long groupId,
                                                             @Valid @RequestBody GroupAssignmentRequest request,
                                                             Authentication authentication) {
        return Result.success(groupTaskAssignmentService.assignGroup((Long) authentication.getPrincipal(), groupId, request));
    }

    @PostMapping("/tasks/assignments")
    public Result<List<DataPackageTaskResponse>> assign(@Valid @RequestBody BatchAssignmentRequest request,
                                                        Authentication authentication) {
        return Result.success(taskService.assignBatch((Long) authentication.getPrincipal(), request));
    }
}
