package com.silverescort.custody.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConfirmReturnRequest(
        @NotBlank(message = "归还核销码不能为空")
        @Size(max = 32, message = "核销码长度不合法")
        String returnCode,
        @Size(max = 512, message = "归还照片URL不能超过512个字符")
        String photoUrl,
        @Size(max = 64, message = "归还照片SHA-256长度不合法")
        String photoSha256
) {
}
