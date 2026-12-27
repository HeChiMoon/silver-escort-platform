package com.silverescort.order.dto;

import jakarta.validation.constraints.Size;

public record CancelOrderRequest(
        @Size(max = 500, message = "取消原因不能超过 500 个字符")
        String reason
) {
}
