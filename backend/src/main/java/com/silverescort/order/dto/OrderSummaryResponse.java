package com.silverescort.order.dto;

import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.enums.PackageType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderSummaryResponse(
        Long orderId,
        String orderNo,
        Long familyUserId,
        Long elderId,
        String elderName,
        String elderPhoneMasked,
        Long escortUserId,
        String escortDisplayName,
        String hospitalName,
        String hospitalCampus,
        String departmentName,
        PackageType packageType,
        String packageDisplayName,
        LocalDateTime appointmentTime,
        BigDecimal baseAmount,
        BigDecimal extraAmount,
        BigDecimal totalAmount,
        OrderStatus status,
        Integer version,
        Integer ratingScore,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
