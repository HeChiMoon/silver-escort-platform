package com.silverescort.profile.dto;

import com.silverescort.domain.enums.EscortAuditStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record EscortProfileResponse(
        Long id,
        Long userId,
        String username,
        String displayName,
        String phoneMasked,
        String realName,
        String idCardMasked,
        String certificateNo,
        String certificatePhotoUrl,
        String serviceArea,
        EscortAuditStatus auditStatus,
        String auditRemark,
        Long auditedBy,
        LocalDateTime auditedAt,
        Integer completedOrders,
        BigDecimal ratingAvg,
        Integer ratingCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
