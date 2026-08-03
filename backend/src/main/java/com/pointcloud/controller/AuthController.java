package com.pointcloud.controller;

import com.pointcloud.dto.*;
import com.pointcloud.service.AuthService;
import com.pointcloud.service.UserManagementService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;
    private final UserManagementService userManagementService;

    public AuthController(AuthService authService, UserManagementService userManagementService) {
        this.authService = authService;
        this.userManagementService = userManagementService;
    }

    @PostMapping("/login")
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return Result.success(authService.login(request));
    }

    @PostMapping("/register")
    public Result<UserSummary> register(@Valid @RequestBody RegisterRequest request) {
        return Result.success(userManagementService.register(request));
    }

    @GetMapping("/me")
    public Result<UserSummary> me(Authentication authentication) {
        return Result.success(userManagementService.getUserSummary(currentUserId(authentication), null));
    }

    private Long currentUserId(Authentication authentication) {
        return (Long) authentication.getPrincipal();
    }
}
