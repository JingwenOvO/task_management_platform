package com.pointcloud.controller;

import com.pointcloud.dto.Result;
import com.pointcloud.dto.ReviewRequest;
import com.pointcloud.dto.ReviewTaskResponse;
import com.pointcloud.dto.PageRequest;
import com.pointcloud.dto.PageResponse;
import com.pointcloud.service.TaskReviewService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;

@RestController @RequestMapping("/reviews") @PreAuthorize("hasRole('ADMIN')")
public class TaskReviewController {
    private final TaskReviewService service;
    public TaskReviewController(TaskReviewService service) { this.service = service; }
    @GetMapping("/pending") public Result<PageResponse<ReviewTaskResponse>> pending(@RequestParam(required=false) Integer page,@RequestParam(required=false) Integer pageSize) { return Result.success(PageRequest.slice(service.pending(),page,pageSize)); }
    @PostMapping("/tasks/{taskId}/start-download") public void start(@PathVariable Long taskId, HttpServletResponse response) throws IOException { service.startReviewAndDownload(taskId, response); }
    @PostMapping("/tasks/{taskId}/cancel") public Result<ReviewTaskResponse> cancel(@PathVariable Long taskId) { return Result.success(service.cancel(taskId)); }
    @PostMapping("/tasks/{taskId}/approve") public Result<ReviewTaskResponse> approve(@PathVariable Long taskId, Authentication authentication) { return Result.success(service.approve((Long) authentication.getPrincipal(), taskId)); }
    @PostMapping("/tasks/{taskId}/reject") public Result<ReviewTaskResponse> reject(@PathVariable Long taskId, @RequestBody ReviewRequest request, Authentication authentication) { return Result.success(service.reject((Long) authentication.getPrincipal(), taskId, request)); }
}
