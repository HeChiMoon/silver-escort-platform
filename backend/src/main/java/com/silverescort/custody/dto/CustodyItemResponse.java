package com.silverescort.custody.dto;

import com.silverescort.domain.entity.CustodyItemEntity;
import com.silverescort.domain.enums.CustodyItemStatus;
import com.silverescort.domain.enums.CustodyItemType;

import java.time.LocalDateTime;

public record CustodyItemResponse(
        Long id,
        Long orderId,
        CustodyItemType itemType,
        String itemName,
        String description,
        CustodyItemStatus status,
        String handoverCode,
        LocalDateTime handoverCodeExpiresAt,
        String handoverPhotoUrl,
        String handoverPhotoSha256,
        LocalDateTime handoverConfirmedAt,
        Long handoverConfirmedBy,
        String returnCode,
        LocalDateTime returnCodeExpiresAt,
        String returnPhotoUrl,
        String returnPhotoSha256,
        LocalDateTime returnConfirmedAt,
        Long returnConfirmedBy,
        Integer version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static CustodyItemResponse from(CustodyItemEntity entity) {
        return new CustodyItemResponse(
                entity.getId(),
                entity.getOrderId(),
                entity.getItemType(),
                entity.getItemName(),
                entity.getDescription(),
                entity.getStatus(),
                entity.getHandoverCode(),
                entity.getHandoverCodeExpiresAt(),
                entity.getHandoverPhotoUrl(),
                entity.getHandoverPhotoSha256(),
                entity.getHandoverConfirmedAt(),
                entity.getHandoverConfirmedBy(),
                entity.getReturnCode(),
                entity.getReturnCodeExpiresAt(),
                entity.getReturnPhotoUrl(),
                entity.getReturnPhotoSha256(),
                entity.getReturnConfirmedAt(),
                entity.getReturnConfirmedBy(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
