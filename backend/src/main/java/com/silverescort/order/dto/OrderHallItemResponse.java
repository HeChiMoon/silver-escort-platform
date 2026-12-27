package com.silverescort.order.dto;

import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.enums.PackageType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderHallItemResponse(
        Long orderId,
        String orderNo,
        String hospitalName,
        String hospitalCampus,
        String departmentName,
        PackageType packageType,
        String packageDisplayName,
        BigDecimal baseAmount,
        LocalDateTime appointmentTime,
        String serviceNote,
        OrderStatus status,
        Integer version,
        String elderPhoneMasked,
        Integer elderAge,
        String careTags,
        String mobilityNote,
        LocalDateTime createdAt
) {
}
