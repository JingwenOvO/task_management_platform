package com.pointcloud.controller;

import com.pointcloud.dto.DataGroupResponse;
import com.pointcloud.dto.DataPackageFrameResponse;
import com.pointcloud.dto.DataPackageResponse;
import com.pointcloud.dto.DataPackageUploadProgressResponse;
import com.pointcloud.dto.Result;
import com.pointcloud.dto.PageRequest;
import com.pointcloud.dto.PageResponse;
import com.pointcloud.service.DataPackageService;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@PreAuthorize("hasRole('ADMIN')")
public class DatasetController {

    private final DataPackageService dataPackageService;

    public DatasetController(DataPackageService dataPackageService) {
        this.dataPackageService = dataPackageService;
    }

    @PostMapping(value = "/data-packages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<DataPackageResponse> uploadDataPackage(@RequestPart("file") MultipartFile file,
                                                          Authentication authentication) {
        return Result.success(dataPackageService.startUpload((Long) authentication.getPrincipal(), file));
    }

    @GetMapping("/data-packages")
    public Result<PageResponse<DataPackageResponse>> listDataPackages(@RequestParam(required = false) Integer page, @RequestParam(required = false) Integer pageSize) {
        return Result.success(PageRequest.slice(dataPackageService.listPackages(), page, pageSize));
    }

    @GetMapping("/data-packages/{id}")
    public Result<DataPackageResponse> getDataPackage(@PathVariable Long id) {
        return Result.success(dataPackageService.getPackage(id));
    }

    @GetMapping("/data-packages/{id}/progress")
    public Result<DataPackageUploadProgressResponse> uploadProgress(@PathVariable Long id) {
        return Result.success(dataPackageService.getUploadProgress(id));
    }

    @DeleteMapping("/data-packages/{id}")
    public Result<Void> deleteDataPackage(@PathVariable Long id) {
        dataPackageService.deletePackage(id);
        return Result.success(null);
    }

    @GetMapping("/data-packages/{id}/groups")
    public Result<List<DataGroupResponse>> dataPackageGroups(@PathVariable Long id) {
        return Result.success(dataPackageService.listGroups(id));
    }

    @GetMapping("/data-packages/{id}/groups/{groupId}/frames")
    public Result<List<DataPackageFrameResponse>> frames(@PathVariable Long id, @PathVariable Long groupId) {
        return Result.success(dataPackageService.listFrames(id, groupId));
    }
}
