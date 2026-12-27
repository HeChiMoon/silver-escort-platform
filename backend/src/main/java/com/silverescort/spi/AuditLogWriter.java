package com.silverescort.spi;

public interface AuditLogWriter {

    void record(
            Long actorUserId,
            String actorRole,
            String action,
            String resourceType,
            String resourceId,
            String detail
    );
}
