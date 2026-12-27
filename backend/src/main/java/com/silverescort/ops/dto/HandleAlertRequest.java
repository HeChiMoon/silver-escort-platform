package com.silverescort.ops.dto;

import jakarta.validation.constraints.Size;

public record HandleAlertRequest(
        String status,

        @Size(max = 500, message = "处理备注不能超过 500 个字符")
        String handledNote
) {
}
