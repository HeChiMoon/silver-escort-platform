package com.silverescort.order.dto;

import com.silverescort.domain.enums.MilestoneType;

import java.time.LocalDateTime;

public record MilestoneResponse(
        Long id,
        Long orderId,
        MilestoneType milestoneType,
        Long actorUserId,
        String actorDisplayName,
        String photoUrl,
        String photoSha256,
        String remark,
        LocalDateTime occurredAt,
        LocalDateTime createdAt
) {
}
