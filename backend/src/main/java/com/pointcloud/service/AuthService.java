package com.pointcloud.service;

import com.pointcloud.dto.LoginRequest;
import com.pointcloud.dto.LoginResponse;
import com.pointcloud.dto.UserSummary;
import com.pointcloud.entity.UserAccount;
import com.pointcloud.repository.UserAccountRepository;
import com.pointcloud.security.JwtTokenService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserAccountRepository userRepository;
    private final UserManagementService userManagementService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;

    public AuthService(UserAccountRepository userRepository, UserManagementService userManagementService,
                       PasswordEncoder passwordEncoder, JwtTokenService jwtTokenService) {
        this.userRepository = userRepository;
        this.userManagementService = userManagementService;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        UserAccount user = userRepository.findByUsername(request.getUsername().trim())
                .orElseThrow(() -> new BadCredentialsException("用户名或密码错误"));
        if (!Boolean.TRUE.equals(user.getEnabled()) || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BadCredentialsException("用户名或密码错误");
        }
        UserSummary summary = userManagementService.getUserSummary(user.getId(), UserManagementService.POINT_CLOUD_POSE);
        return new LoginResponse(jwtTokenService.createToken(user), summary);
    }
}
