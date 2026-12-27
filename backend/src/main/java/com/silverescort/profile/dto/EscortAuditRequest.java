package com.silverescort.profile.dto;

import com.silverescort.domain.enums.EscortAuditStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record EscortAuditRequest(
        @NotNull(message = "审核状态不能为空")
        EscortAuditStatus auditStatus,

        @Size(max = 500, message = "审核备注不能超过 500 个字符")
        String auditRemark
) {
}
