package com.silverescort.spi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.common.TraceIdFilter;
import com.silverescort.domain.entity.AuditLogEntity;
import com.silverescort.domain.entity.CustodyItemEntity;
import com.silverescort.domain.entity.IdempotencyRecordEntity;
import com.silverescort.domain.enums.CustodyItemStatus;
import com.silverescort.domain.mapper.AuditLogMapper;
import com.silverescort.domain.mapper.CustodyItemMapper;
import com.silverescort.domain.mapper.IdempotencyRecordMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.function.Supplier;

@Configuration
@Order(Ordered.LOWEST_PRECEDENCE)
public class FallbackSpiConfig {

    @Bean
    @ConditionalOnMissingBean(CustodyCompletionGuard.class)
    public CustodyCompletionGuard fallbackCustodyCompletionGuard(CustodyItemMapper custodyItemMapper) {
        return new CustodyCompletionGuard() {
            @Override
            public void assertOrderCanComplete(Long orderId) {
                long unreturned = countUnreturnedItems(orderId);
                if (unreturned > 0) {
                    throw new BizException(
                            ErrorCode.UNRETURNED_CUSTODY_ITEMS,
                            "存在 " + unreturned + " 件未归还的重要医疗物件，无法完成订单"
                    );
                }
            }

            @Override
            public long countUnreturnedItems(Long orderId) {
                Long count = custodyItemMapper.selectCount(new LambdaQueryWrapper<CustodyItemEntity>()
                        .eq(CustodyItemEntity::getOrderId, orderId)
                        .ne(CustodyItemEntity::getStatus, CustodyItemStatus.RETURNED));
                return count == null ? 0L : count;
            }
        };
    }

    @Bean
    @ConditionalOnMissingBean(AuditLogWriter.class)
    public AuditLogWriter fallbackAuditLogWriter(AuditLogMapper auditLogMapper) {
        return (actorUserId, actorRole, action, resourceType, resourceId, detail) -> {
            AuditLogEntity entity = new AuditLogEntity();
            entity.setTraceId(TraceIdFilter.currentTraceId());
            entity.setActorUserId(actorUserId);
            entity.setActorRole(actorRole);
            entity.setAction(action);
            entity.setResourceType(resourceType);
            entity.setResourceId(resourceId);
            entity.setDetail(truncate(detail, 1000));
            entity.setClientIp(TraceIdFilter.currentClientIp());
            entity.setCreatedAt(LocalDateTime.now());
            auditLogMapper.insert(entity);
        };
    }

    @Bean
    @ConditionalOnMissingBean(IdempotencyExecutor.class)
    public IdempotencyExecutor fallbackIdempotencyExecutor(
            IdempotencyRecordMapper idempotencyRecordMapper,
            ObjectMapper objectMapper
    ) {
        return new IdempotencyExecutor() {
            @Override
            public <T> T execute(
                    Long userId,
                    String requestPath,
                    String idempotencyKey,
                    Object requestPayload,
                    Class<T> responseType,
                    Supplier<T> action
            ) {
                if (idempotencyKey == null || idempotencyKey.isBlank()) {
                    return action.get();
                }
                String normalizedKey = idempotencyKey.trim();
                String requestHash = HashUtils.sha256Hex(serializeQuietly(objectMapper, requestPayload));
                IdempotencyRecordEntity record = new IdempotencyRecordEntity();
                record.setIdempotencyKey(normalizedKey);
                record.setUserId(userId);
                record.setRequestPath(requestPath);
                record.setRequestHash(requestHash);
                record.setStatus("PROCESSING");
                record.setExpiresAt(LocalDateTime.now().plusHours(24));
                record.setCreatedAt(LocalDateTime.now());

                try {
                    idempotencyRecordMapper.insert(record);
                } catch (DuplicateKeyException ex) {
                    IdempotencyRecordEntity existing = idempotencyRecordMapper.selectOne(
                            new LambdaQueryWrapper<IdempotencyRecordEntity>()
                                    .eq(IdempotencyRecordEntity::getUserId, userId)
                                    .eq(IdempotencyRecordEntity::getRequestPath, requestPath)
                                    .eq(IdempotencyRecordEntity::getIdempotencyKey, normalizedKey)
                    );
                    if (existing == null) {
                        throw new BizException(ErrorCode.IDEMPOTENCY_CONFLICT);
                    }
                    if (!Objects.equals(existing.getRequestHash(), requestHash)) {
                        throw new BizException(ErrorCode.IDEMPOTENCY_CONFLICT, "相同幂等键的请求体不一致");
                    }
                    if ("COMPLETED".equals(existing.getStatus())) {
                        return deserializeQuietly(objectMapper, existing.getResponseBody(), responseType);
                    }
                    throw new BizException(ErrorCode.IDEMPOTENCY_CONFLICT, "相同请求正在处理中，请稍后重试");
                }

                try {
                    T result = action.get();
                    record.setStatus("COMPLETED");
                    record.setResponseStatus(200);
                    record.setResponseBody(serializeQuietly(objectMapper, result));
                    idempotencyRecordMapper.updateById(record);
                    return result;
                } catch (RuntimeException ex) {
                    idempotencyRecordMapper.deleteById(record.getId());
                    throw ex;
                }
            }
        };
    }

    @Bean
    @ConditionalOnMissingBean(OrderProgressEventPublisher.class)
    public OrderProgressEventPublisher fallbackOrderProgressEventPublisher() {
        return (orderId, eventType, payload) -> {
        };
    }

    private String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen);
    }

    private String serializeQuietly(ObjectMapper objectMapper, Object payload) {
        if (payload == null) {
            return "";
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "请求序列化失败", e);
        }
    }

    private <T> T deserializeQuietly(ObjectMapper objectMapper, String body, Class<T> responseType) {
        if (body == null || body.isBlank() || responseType == Void.class) {
            return null;
        }
        try {
            return objectMapper.readValue(body, responseType);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "幂等响应反序列化失败", e);
        }
    }
}
