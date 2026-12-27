package com.silverescort.custody.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConfirmHandoverRequest(
        @NotBlank(message = "交接核销码不能为空")
        @Size(max = 32, message = "核销码长度不合法")
        String handoverCode,
        @Size(max = 512, message = "交接照片URL不能超过512个字符")
        String photoUrl,
        @Size(max = 64, message = "交接照片SHA-256长度不合法")
        String photoSha256
) {
}
