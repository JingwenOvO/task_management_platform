package com.pointcloud.controller;
import com.pointcloud.dto.OverviewResponse;
import com.pointcloud.dto.Result;
import com.pointcloud.service.OverviewService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
@RestController @PreAuthorize("hasRole('ADMIN')")
public class OverviewController { private final OverviewService service; public OverviewController(OverviewService service){this.service=service;} @GetMapping("/overview") public Result<OverviewResponse> overview(){return Result.success(service.getOverview());} }
