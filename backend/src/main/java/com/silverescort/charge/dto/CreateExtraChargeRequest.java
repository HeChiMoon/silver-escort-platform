package com.silverescort.charge.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateExtraChargeRequest(
        @NotBlank(message = "增项原因不能为空")
        @Size(max = 500, message = "增项原因不能超过500个字符")
        String reason,
        @NotNull(message = "增项金额不能为空")
        @DecimalMin(value = "0.01", message = "增项金额必须大于0")
        @DecimalMax(value = "5000.00", message = "单笔增项金额不能超过5000元")
        BigDecimal amount,
        @Size(max = 512, message = "凭证照片URL不能超过512个字符")
        String evidencePhotoUrl
) {
}
