package com.silverescort.order.dto;

import java.time.LocalDateTime;

public record OrderProgressEvent(
        Long orderId,
        String eventType,
        Object payload,
        LocalDateTime publishedAt
) {
}
