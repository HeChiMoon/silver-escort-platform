package com.silverescort.order.dto;

import com.silverescort.domain.enums.OrderStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ArbitrateOrderRequest(
        @NotNull(message = "仲裁目标状态不能为空")
        OrderStatus targetStatus,
        @NotBlank(message = "仲裁说明不能为空")
        @Size(max = 500, message = "仲裁说明不能超过 500 个字符")
        String resolution,
        Boolean forceClose
) {
}
