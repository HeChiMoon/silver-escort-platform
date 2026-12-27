package com.silverescort.charge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.OrderAccessHelper;
import com.silverescort.charge.dto.CreateExtraChargeRequest;
import com.silverescort.charge.dto.ExtraChargeResponse;
import com.silverescort.charge.dto.ReviewExtraChargeRequest;
import com.silverescort.charge.mapper.ExtraChargeAtomicMapper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.domain.entity.OrderExtraChargeEntity;
import com.silverescort.domain.enums.ExtraChargeStatus;
import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.mapper.OrderExtraChargeMapper;
import com.silverescort.spi.AuditLogWriter;
import com.silverescort.spi.OrderProgressEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class ExtraChargeService {

    private static final BigDecimal MAX_CHARGE_AMOUNT = new BigDecimal("5000.00");
    private static final Set<OrderStatus> CHARGEABLE_ORDER_STATUSES = EnumSet.of(
            OrderStatus.ACCEPTED,
            OrderStatus.ARRIVED,
            OrderStatus.IN_SERVICE
    );

    private final OrderExtraChargeMapper orderExtraChargeMapper;
    private final ExtraChargeAtomicMapper extraChargeAtomicMapper;
    private final OrderAccessHelper orderAccessHelper;
    private final AuditLogWriter auditLogWriter;
    private final OrderProgressEventPublisher orderProgressEventPublisher;

    public ExtraChargeService(
            OrderExtraChargeMapper orderExtraChargeMapper,
            ExtraChargeAtomicMapper extraChargeAtomicMapper,
            OrderAccessHelper orderAccessHelper,
            AuditLogWriter auditLogWriter,
            OrderProgressEventPublisher orderProgressEventPublisher
    ) {
        this.orderExtraChargeMapper = orderExtraChargeMapper;
        this.extraChargeAtomicMapper = extraChargeAtomicMapper;
        this.orderAccessHelper = orderAccessHelper;
        this.auditLogWriter = auditLogWriter;
        this.orderProgressEventPublisher = orderProgressEventPublisher;
    }

    @Transactional
    public ExtraChargeResponse createCharge(Long orderId, CreateExtraChargeRequest request, AuthUser user) {
        orderAccessHelper.requireOrderAssignedEscort(orderId, user);
        OrderStatus lockedOrderStatus = extraChargeAtomicMapper.lockOrderForExtraCharge(orderId);
        if (lockedOrderStatus == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        if (!CHARGEABLE_ORDER_STATUSES.contains(lockedOrderStatus)) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "当前订单状态不允许提交增项费用申请");
        }
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "增项原因不能为空");
        }
        BigDecimal normalizedAmount = validateAndNormalizeAmount(request.amount());
        String trimmedReason = request.reason().trim();
        if (trimmedReason.length() > 500) {
            throw new BizException(ErrorCode.BAD_REQUEST, "增项原因不能超过500个字符");
        }

        LocalDateTime now = LocalDateTime.now();
        OrderExtraChargeEntity entity = new OrderExtraChargeEntity();
        entity.setOrderId(orderId);
        entity.setRequestedBy(user.userId());
        entity.setReason(trimmedReason);
        entity.setAmount(normalizedAmount);
        entity.setEvidencePhotoUrl(trimToNull(request.evidencePhotoUrl()));
        entity.setStatus(ExtraChargeStatus.PENDING);
        entity.setVersion(0);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        orderExtraChargeMapper.insert(entity);

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "EXTRA_CHARGE_CREATED",
                "ORDER_EXTRA_CHARGE",
                String.valueOf(entity.getId()),
                "orderId=" + orderId + ",amount=" + normalizedAmount + ",reason=" + trimmedReason
        );

        ExtraChargeResponse response = ExtraChargeResponse.from(entity);
        orderProgressEventPublisher.publish(
                orderId,
                "EXTRA_CHARGE_EVENT",
                Map.of("action", "CREATED", "charge", response)
        );
        return response;
    }

    public List<ExtraChargeResponse> listCharges(Long orderId, AuthUser user) {
        orderAccessHelper.requireOrderAccessible(orderId, user);
        List<OrderExtraChargeEntity> entities = orderExtraChargeMapper.selectList(
                new LambdaQueryWrapper<OrderExtraChargeEntity>()
                        .eq(OrderExtraChargeEntity::getOrderId, orderId)
                        .orderByAsc(OrderExtraChargeEntity::getId)
        );
        return entities.stream().map(ExtraChargeResponse::from).toList();
    }

    @Transactional
    public ExtraChargeResponse approveCharge(
            Long orderId,
            Long chargeId,
            ReviewExtraChargeRequest request,
            AuthUser user
    ) {
        orderAccessHelper.requireOrderFamilyOwner(orderId, user);
        OrderExtraChargeEntity existing = requireChargeInOrder(orderId, chargeId);
        if (existing.getStatus() != ExtraChargeStatus.PENDING) {
            throw new BizException(ErrorCode.CONFLICT, "该增项费用已处理，不能重复审批");
        }

        LocalDateTime now = LocalDateTime.now();
        String remark = request == null ? null : trimToNull(request.reviewRemark());
        int affected = extraChargeAtomicMapper.reviewChargeAtomically(
                chargeId,
                orderId,
                ExtraChargeStatus.APPROVED,
                user.userId(),
                remark,
                now,
                existing.getVersion()
        );
        if (affected != 1) {
            throw new BizException(ErrorCode.CONFLICT, "增项费用状态已变更，请勿重复审批");
        }

        int orderUpdated = extraChargeAtomicMapper.addApprovedExtraAmountToOrder(orderId, existing.getAmount(), now);
        if (orderUpdated != 1) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "当前订单状态不允许审批增项费用");
        }

        OrderExtraChargeEntity updated = orderExtraChargeMapper.selectById(chargeId);
        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "EXTRA_CHARGE_APPROVED",
                "ORDER_EXTRA_CHARGE",
                String.valueOf(chargeId),
                "orderId=" + orderId + ",amount=" + existing.getAmount()
        );

        ExtraChargeResponse response = ExtraChargeResponse.from(updated);
        orderProgressEventPublisher.publish(
                orderId,
                "EXTRA_CHARGE_EVENT",
                Map.of("action", "APPROVED", "charge", response)
        );
        return response;
    }

    @Transactional
    public ExtraChargeResponse rejectCharge(
            Long orderId,
            Long chargeId,
            ReviewExtraChargeRequest request,
            AuthUser user
    ) {
        orderAccessHelper.requireOrderFamilyOwner(orderId, user);
        OrderExtraChargeEntity existing = requireChargeInOrder(orderId, chargeId);
        if (existing.getStatus() != ExtraChargeStatus.PENDING) {
            throw new BizException(ErrorCode.CONFLICT, "该增项费用已处理，不能重复驳回");
        }

        LocalDateTime now = LocalDateTime.now();
        String remark = request == null ? null : trimToNull(request.reviewRemark());
        int affected = extraChargeAtomicMapper.reviewChargeAtomically(
                chargeId,
                orderId,
                ExtraChargeStatus.REJECTED,
                user.userId(),
                remark,
                now,
                existing.getVersion()
        );
        if (affected != 1) {
            throw new BizException(ErrorCode.CONFLICT, "增项费用状态已变更，请勿重复操作");
        }

        OrderExtraChargeEntity updated = orderExtraChargeMapper.selectById(chargeId);
        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "EXTRA_CHARGE_REJECTED",
                "ORDER_EXTRA_CHARGE",
                String.valueOf(chargeId),
                "orderId=" + orderId + ",amount=" + existing.getAmount()
        );

        ExtraChargeResponse response = ExtraChargeResponse.from(updated);
        orderProgressEventPublisher.publish(
                orderId,
                "EXTRA_CHARGE_EVENT",
                Map.of("action", "REJECTED", "charge", response)
        );
        return response;
    }

    private OrderExtraChargeEntity requireChargeInOrder(Long orderId, Long chargeId) {
        if (chargeId == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "增项费用 ID 不能为空");
        }
        OrderExtraChargeEntity entity = orderExtraChargeMapper.selectById(chargeId);
        if (entity == null || !Objects.equals(entity.getOrderId(), orderId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "增项费用记录不存在");
        }
        return entity;
    }

    private BigDecimal validateAndNormalizeAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "增项金额必须大于0");
        }
        if (amount.compareTo(MAX_CHARGE_AMOUNT) > 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "单笔增项金额不能超过5000元");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new BizException(ErrorCode.BAD_REQUEST, "增项金额最多保留两位小数");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
