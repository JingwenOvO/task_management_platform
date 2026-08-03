package com.pointcloud.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;

@Data
public class RegisterRequest {
    @NotBlank(message = "用户名不能为空")
    @Pattern(regexp = "^[A-Za-z0-9_-]{3,64}$", message = "用户名只能使用 3 至 64 位字母、数字、下划线或连字符")
    private String username;

    @NotBlank(message = "显示名称不能为空")
    @Size(max = 128, message = "显示名称不能超过 128 个字符")
    private String displayName;

    @NotBlank(message = "密码不能为空")
    @Size(min = 6, max = 128, message = "密码长度应为 6 至 128 位")
    private String password;
}
