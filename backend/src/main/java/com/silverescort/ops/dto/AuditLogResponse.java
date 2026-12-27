package com.silverescort.ops.dto;

import java.time.LocalDateTime;

public record AuditLogResponse(
        Long id,
        String traceId,
        Long actorUserId,
        String actorRole,
        String action,
        String resourceType,
        String resourceId,
        String detail,
        String clientIp,
        LocalDateTime createdAt
) {
}
