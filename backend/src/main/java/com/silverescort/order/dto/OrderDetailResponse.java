package com.silverescort.order.dto;

import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.enums.PackageType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderDetailResponse(
        Long orderId,
        String orderNo,
        Long familyUserId,
        String familyDisplayName,
        Long elderId,
        String elderName,
        Integer elderAge,
        String elderPhone,
        String elderPhoneMasked,
        String emergencyContactName,
        String emergencyContactPhone,
        String careTags,
        String mobilityNote,
        Long escortUserId,
        String escortDisplayName,
        String escortPhoneMasked,
        BigDecimal escortRatingAvg,
        Integer escortCompletedOrders,
        String hospitalName,
        String hospitalCampus,
        String departmentName,
        PackageType packageType,
        String packageDisplayName,
        LocalDateTime appointmentTime,
        String serviceNote,
        BigDecimal baseAmount,
        BigDecimal extraAmount,
        BigDecimal totalAmount,
        OrderStatus status,
        Integer version,
        LocalDateTime acceptedAt,
        LocalDateTime arrivedAt,
        LocalDateTime startedAt,
        LocalDateTime completedAt,
        LocalDateTime cancelledAt,
        String cancelReason,
        Integer ratingScore,
        String ratingComment,
        LocalDateTime ratedAt,
        String disputeReason,
        String disputeResolution,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<MilestoneResponse> milestones
) {
}
