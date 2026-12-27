package com.silverescort.ops.dto;

import com.silverescort.domain.enums.AlertStatus;
import com.silverescort.domain.enums.AlertType;

import java.time.LocalDateTime;

public record OrderAlertResponse(
        Long id,
        Long orderId,
        AlertType alertType,
        String alertKey,
        String severity,
        String message,
        AlertStatus status,
        Long handledBy,
        String handledNote,
        LocalDateTime handledAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
