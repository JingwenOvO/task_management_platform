package com.pointcloud.controller;

import com.pointcloud.domain.TaskStatus;
import com.pointcloud.domain.MyTaskTab;
import com.pointcloud.dto.DataPackageTaskResponse;
import com.pointcloud.dto.PageRequest;
import com.pointcloud.dto.PageResponse;
import com.pointcloud.dto.Result;
import com.pointcloud.service.DataPackageTaskService;
import com.pointcloud.service.DataPackageTaskDownloadService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import com.pointcloud.dto.SubmissionResponse;
import com.pointcloud.service.TaskSubmissionService;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@PreAuthorize("hasRole('ANNOTATOR')")
public class MyTaskController {

    private final DataPackageTaskService taskService;
    private final DataPackageTaskDownloadService taskDownloadService;
    private final TaskSubmissionService taskSubmissionService;

    public MyTaskController(DataPackageTaskService taskService, DataPackageTaskDownloadService taskDownloadService, TaskSubmissionService taskSubmissionService) {
        this.taskService = taskService;
        this.taskDownloadService = taskDownloadService;
        this.taskSubmissionService = taskSubmissionService;
    }

    @GetMapping("/my/tasks")
    public Result<PageResponse<DataPackageTaskResponse>> list(@RequestParam(required = false) TaskStatus status, @RequestParam(required = false) MyTaskTab tab, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer pageSize,
                                                       Authentication authentication) {
        List<DataPackageTaskResponse> values = taskService.listMyTasks((Long) authentication.getPrincipal(), status);
        if (tab != null) values.removeIf(item -> !tab.includes(item.getStatus()));
        return Result.success(PageRequest.slice(values,page,pageSize));
    }

    @GetMapping("/my/tasks/tab-counts")
    public Result<Map<String, Long>> tabCounts(Authentication authentication) {
        List<DataPackageTaskResponse> values = taskService.listMyTasks((Long) authentication.getPrincipal(), null);
        Map<String, Long> counts = new LinkedHashMap<>();
        for (MyTaskTab tab : MyTaskTab.values()) {
            counts.put(tab.name(), values.stream().filter(item -> tab.includes(item.getStatus())).count());
        }
        return Result.success(counts);
    }

    @GetMapping("/tasks/{taskId}/download")
    public void download(@PathVariable Long taskId, Authentication authentication,
                         HttpServletResponse response) throws IOException {
        taskDownloadService.download((Long) authentication.getPrincipal(), taskId, response);
    }

    @GetMapping("/my/tasks/download")
    public void downloadAll(Authentication authentication, HttpServletResponse response) throws IOException {
        taskDownloadService.downloadAll((Long) authentication.getPrincipal(), response);
    }

    @PostMapping(value = "/tasks/{taskId}/submissions", consumes = "multipart/form-data")
    public Result<SubmissionResponse> submit(@PathVariable Long taskId, @RequestPart("file") MultipartFile file,
                                              Authentication authentication) throws IOException {
        return Result.success(taskSubmissionService.submit((Long) authentication.getPrincipal(), taskId, file));
    }
}
