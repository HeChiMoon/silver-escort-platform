package com.silverescort.charge.dto;

import com.silverescort.domain.entity.OrderExtraChargeEntity;
import com.silverescort.domain.enums.ExtraChargeStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ExtraChargeResponse(
        Long id,
        Long orderId,
        Long requestedBy,
        String reason,
        BigDecimal amount,
        String evidencePhotoUrl,
        ExtraChargeStatus status,
        Long reviewedBy,
        String reviewRemark,
        LocalDateTime reviewedAt,
        Integer version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static ExtraChargeResponse from(OrderExtraChargeEntity entity) {
        return new ExtraChargeResponse(
                entity.getId(),
                entity.getOrderId(),
                entity.getRequestedBy(),
                entity.getReason(),
                entity.getAmount(),
                entity.getEvidencePhotoUrl(),
                entity.getStatus(),
                entity.getReviewedBy(),
                entity.getReviewRemark(),
                entity.getReviewedAt(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
