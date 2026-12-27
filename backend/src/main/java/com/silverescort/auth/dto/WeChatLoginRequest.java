package com.silverescort.auth.dto;

import com.silverescort.domain.enums.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WeChatLoginRequest(
        @NotBlank(message = "微信登录凭证 code 不能为空")
        @Size(max = 128, message = "微信登录凭证长度不能超过 128 个字符")
        String code,

        @Size(max = 64, message = "显示名称不能超过 64 个字符")
        String displayName,

        UserRole role
) {
}
