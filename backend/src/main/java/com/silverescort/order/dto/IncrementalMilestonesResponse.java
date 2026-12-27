package com.silverescort.order.dto;

import com.silverescort.domain.enums.OrderStatus;

import java.util.List;

public record IncrementalMilestonesResponse(
        Long orderId,
        OrderStatus orderStatus,
        Long latestMilestoneId,
        boolean hasMore,
        List<MilestoneResponse> milestones
) {
}
