package com.silverescort.auth.dto;

import com.silverescort.domain.enums.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "用户名不能为空")
        @Size(min = 3, max = 64, message = "用户名长度需在 3 到 64 个字符之间")
        @Pattern(regexp = "^[a-zA-Z0-9_.-]+$", message = "用户名仅支持字母、数字及 _.-")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(min = 6, max = 64, message = "密码长度需在 6 到 64 个字符之间")
        String password,

        @NotBlank(message = "显示名称不能为空")
        @Size(max = 64, message = "显示名称不能超过 64 个字符")
        String displayName,

        @Size(max = 32, message = "手机号长度不能超过 32 个字符")
        String phone,

        UserRole role
) {
}
