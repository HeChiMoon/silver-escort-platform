package com.silverescort.order.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RateOrderRequest(
        @NotNull(message = "评分不能为空")
        @Min(value = 1, message = "评分不能低于 1 分")
        @Max(value = 5, message = "评分不能高于 5 分")
        Integer score,
        @Size(max = 500, message = "评价内容不能超过 500 个字符")
        String comment
) {
}
