package com.silverescort.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.OrderAccessHelper;
import com.silverescort.common.PageResponse;
import com.silverescort.common.TraceIdFilter;
import com.silverescort.domain.entity.AuditLogEntity;
import com.silverescort.domain.mapper.AuditLogMapper;
import com.silverescort.ops.dto.AuditLogResponse;
import com.silverescort.spi.AuditLogWriter;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class AuditLogService implements AuditLogWriter {

    private final AuditLogMapper auditLogMapper;
    private final OrderAccessHelper orderAccessHelper;

    public AuditLogService(AuditLogMapper auditLogMapper, OrderAccessHelper orderAccessHelper) {
        this.auditLogMapper = auditLogMapper;
        this.orderAccessHelper = orderAccessHelper;
    }

    @Override
    public void record(
            Long actorUserId,
            String actorRole,
            String action,
            String resourceType,
            String resourceId,
            String detail
    ) {
        AuditLogEntity entity = new AuditLogEntity();
        entity.setTraceId(truncate(TraceIdFilter.currentTraceId(), 64));
        entity.setActorUserId(actorUserId);
        entity.setActorRole(truncate(actorRole, 16));
        entity.setAction(truncate(action == null || action.isBlank() ? "UNKNOWN" : action.trim(), 64));
        entity.setResourceType(truncate(resourceType == null || resourceType.isBlank() ? "UNKNOWN" : resourceType.trim(), 64));
        entity.setResourceId(truncate(resourceId, 64));
        entity.setDetail(truncate(detail, 1000));
        entity.setClientIp(truncate(TraceIdFilter.currentClientIp(), 64));
        entity.setCreatedAt(LocalDateTime.now());
        auditLogMapper.insert(entity);
    }

    public PageResponse<AuditLogResponse> queryLogs(
            AuthUser currentUser,
            String action,
            String resourceType,
            Long actorUserId,
            int page,
            int size
    ) {
        orderAccessHelper.requireAdmin(currentUser);
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        String normalizedAction = trimToNull(action);
        String normalizedResourceType = trimToNull(resourceType);

        LambdaQueryWrapper<AuditLogEntity> query = new LambdaQueryWrapper<AuditLogEntity>()
                .eq(normalizedAction != null, AuditLogEntity::getAction, normalizedAction)
                .eq(normalizedResourceType != null, AuditLogEntity::getResourceType, normalizedResourceType)
                .eq(actorUserId != null, AuditLogEntity::getActorUserId, actorUserId)
                .orderByDesc(AuditLogEntity::getId);

        Page<AuditLogEntity> result = auditLogMapper.selectPage(new Page<>(safePage, safeSize), query);
        List<AuditLogResponse> items = result.getRecords().stream()
                .map(this::toResponse)
                .toList();
        return PageResponse.of(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    private AuditLogResponse toResponse(AuditLogEntity entity) {
        return new AuditLogResponse(
                entity.getId(),
                entity.getTraceId(),
                entity.getActorUserId(),
                entity.getActorRole(),
                entity.getAction(),
                entity.getResourceType(),
                entity.getResourceId(),
                entity.getDetail(),
                entity.getClientIp(),
                entity.getCreatedAt()
        );
    }

    private String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen);
    }

    private String trimToNull(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
