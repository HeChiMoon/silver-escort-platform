package com.silverescort.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.domain.entity.IdempotencyRecordEntity;
import com.silverescort.domain.mapper.IdempotencyRecordMapper;
import com.silverescort.spi.IdempotencyExecutor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.function.Supplier;

@Service
public class IdempotencyService implements IdempotencyExecutor {

    private static final String STATUS_PROCESSING = "PROCESSING";
    private static final String STATUS_COMPLETED = "COMPLETED";
    private static final String STATUS_UNCERTAIN = "UNCERTAIN";
    private static final long PROCESSING_LEASE_MINUTES = 2L;
    private static final long COMPLETED_TTL_HOURS = 24L;
    private static final long UNCERTAIN_TTL_HOURS = 24L;

    private final IdempotencyRecordMapper idempotencyRecordMapper;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate requiresNewTx;

    public IdempotencyService(
            IdempotencyRecordMapper idempotencyRecordMapper,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager
    ) {
        this.idempotencyRecordMapper = idempotencyRecordMapper;
        this.objectMapper = objectMapper;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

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
        if (normalizedKey.length() > 128) {
            throw new BizException(ErrorCode.BAD_REQUEST, "幂等键长度不能超过 128 个字符");
        }
        Long safeUserId = userId == null ? 0L : userId;
        String normalizedPath = normalizePath(requestPath);
        String requestHash = HashUtils.sha256Hex(serializeQuietly(requestPayload));

        Long acquiredRecordId = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                acquiredRecordId = insertProcessingRecord(safeUserId, normalizedPath, normalizedKey, requestHash);
                break;
            } catch (DuplicateKeyException ex) {
                IdempotencyRecordEntity existing = findExistingRecord(safeUserId, normalizedPath, normalizedKey);
                if (existing == null) {
                    continue;
                }
                LocalDateTime now = LocalDateTime.now();
                if (existing.getExpiresAt() != null && existing.getExpiresAt().isBefore(now)) {
                    deleteExpiredRecord(existing.getId(), existing.getStatus(), now);
                    continue;
                }
                if (!Objects.equals(existing.getRequestHash(), requestHash)) {
                    throw new BizException(ErrorCode.IDEMPOTENCY_CONFLICT, "相同幂等键的请求体不一致");
                }
                if (STATUS_COMPLETED.equals(existing.getStatus())) {
                    return deserializeQuietly(existing.getResponseBody(), responseType);
                }
                if (STATUS_UNCERTAIN.equals(existing.getStatus())) {
                    throw new BizException(ErrorCode.IDEMPOTENCY_CONFLICT, "请求可能已执行，请查询结果确认，切勿重复提交");
                }
                throw new BizException(ErrorCode.IDEMPOTENCY_CONFLICT, "相同请求正在处理中，请稍后重试");
            }
        }

        if (acquiredRecordId == null) {
            throw new BizException(ErrorCode.IDEMPOTENCY_CONFLICT, "幂等键并发冲突，请稍后重试");
        }

        T result;
        try {
            result = action.get();
        } catch (RuntimeException | Error ex) {
            deleteRecordSafely(acquiredRecordId, ex);
            throw ex;
        }
        int updated;
        try {
            String responseBody = serializeQuietly(result);
            updated = markCompleted(acquiredRecordId, responseBody);
        } catch (RuntimeException | Error persistEx) {
            markUncertainSafely(acquiredRecordId, persistEx);
            throw persistEx;
        }
        if (updated != 1) {
            throw new BizException(ErrorCode.IDEMPOTENCY_CONFLICT, "幂等记录状态已变更，请查询结果确认");
        }
        return result;
    }

    private Long insertProcessingRecord(
            Long userId,
            String requestPath,
            String idempotencyKey,
            String requestHash
    ) {
        return requiresNewTx.execute(status -> {
            LocalDateTime now = LocalDateTime.now();
            IdempotencyRecordEntity entity = new IdempotencyRecordEntity();
            entity.setIdempotencyKey(idempotencyKey);
            entity.setUserId(userId);
            entity.setRequestPath(requestPath);
            entity.setRequestHash(requestHash);
            entity.setStatus(STATUS_PROCESSING);
            entity.setExpiresAt(now.plusMinutes(PROCESSING_LEASE_MINUTES));
            entity.setCreatedAt(now);
            idempotencyRecordMapper.insert(entity);
            return entity.getId();
        });
    }

    private IdempotencyRecordEntity findExistingRecord(Long userId, String requestPath, String idempotencyKey) {
        return requiresNewTx.execute(status -> idempotencyRecordMapper.selectOne(
                new LambdaQueryWrapper<IdempotencyRecordEntity>()
                        .eq(IdempotencyRecordEntity::getUserId, userId)
                        .eq(IdempotencyRecordEntity::getRequestPath, requestPath)
                        .eq(IdempotencyRecordEntity::getIdempotencyKey, idempotencyKey)
        ));
    }

    private void deleteExpiredRecord(Long recordId, String expectedStatus, LocalDateTime now) {
        requiresNewTx.executeWithoutResult(status -> idempotencyRecordMapper.delete(
                new LambdaQueryWrapper<IdempotencyRecordEntity>()
                        .eq(IdempotencyRecordEntity::getId, recordId)
                        .eq(IdempotencyRecordEntity::getStatus, expectedStatus)
                        .lt(IdempotencyRecordEntity::getExpiresAt, now)
        ));
    }

    private int markCompleted(Long recordId, String responseBody) {
        LocalDateTime completedExpiresAt = LocalDateTime.now().plusHours(COMPLETED_TTL_HOURS);
        Integer updated = requiresNewTx.execute(status -> idempotencyRecordMapper.update(
                null,
                new LambdaUpdateWrapper<IdempotencyRecordEntity>()
                        .eq(IdempotencyRecordEntity::getId, recordId)
                        .eq(IdempotencyRecordEntity::getStatus, STATUS_PROCESSING)
                        .set(IdempotencyRecordEntity::getStatus, STATUS_COMPLETED)
                        .set(IdempotencyRecordEntity::getResponseStatus, 200)
                        .set(IdempotencyRecordEntity::getResponseBody, responseBody)
                        .set(IdempotencyRecordEntity::getExpiresAt, completedExpiresAt)
        ));
        return updated == null ? 0 : updated;
    }

    private void markUncertainSafely(Long recordId, Throwable originalError) {
        try {
            LocalDateTime uncertainExpiresAt = LocalDateTime.now().plusHours(UNCERTAIN_TTL_HOURS);
            requiresNewTx.executeWithoutResult(status -> idempotencyRecordMapper.update(
                    null,
                    new LambdaUpdateWrapper<IdempotencyRecordEntity>()
                            .eq(IdempotencyRecordEntity::getId, recordId)
                            .eq(IdempotencyRecordEntity::getStatus, STATUS_PROCESSING)
                            .set(IdempotencyRecordEntity::getStatus, STATUS_UNCERTAIN)
                            .set(IdempotencyRecordEntity::getExpiresAt, uncertainExpiresAt)
            ));
        } catch (Throwable markEx) {
            originalError.addSuppressed(markEx);
        }
    }

    private void deleteRecordSafely(Long recordId, Throwable originalError) {
        try {
            requiresNewTx.executeWithoutResult(status -> idempotencyRecordMapper.delete(
                    new LambdaQueryWrapper<IdempotencyRecordEntity>()
                            .eq(IdempotencyRecordEntity::getId, recordId)
                            .eq(IdempotencyRecordEntity::getStatus, STATUS_PROCESSING)
            ));
        } catch (Throwable deleteEx) {
            originalError.addSuppressed(deleteEx);
        }
    }

    private String normalizePath(String requestPath) {
        if (requestPath == null) {
            return "";
        }
        String trimmed = requestPath.trim();
        return trimmed.length() > 255 ? trimmed.substring(0, 255) : trimmed;
    }

    private String serializeQuietly(Object payload) {
        if (payload == null) {
            return "";
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "请求序列化失败", ex);
        }
    }

    private <T> T deserializeQuietly(String body, Class<T> responseType) {
        if (body == null || body.isBlank() || responseType == Void.class) {
            return null;
        }
        try {
            return objectMapper.readValue(body, responseType);
        } catch (JsonProcessingException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "幂等响应反序列化失败", ex);
        }
    }
}
