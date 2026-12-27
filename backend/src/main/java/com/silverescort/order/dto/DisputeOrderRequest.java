package com.silverescort.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DisputeOrderRequest(
        @NotBlank(message = "纠纷原因不能为空")
        @Size(max = 500, message = "纠纷原因不能超过 500 个字符")
        String reason
) {
}
