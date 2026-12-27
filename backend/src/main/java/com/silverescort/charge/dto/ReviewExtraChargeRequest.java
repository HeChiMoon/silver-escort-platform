package com.silverescort.charge.dto;

import jakarta.validation.constraints.Size;

public record ReviewExtraChargeRequest(
        @Size(max = 500, message = "审批备注不能超过500个字符")
        String reviewRemark
) {
}
