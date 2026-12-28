package com.silverescort.custody;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.OrderAccessHelper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.custody.dto.ConfirmHandoverRequest;
import com.silverescort.custody.dto.ConfirmReturnRequest;
import com.silverescort.custody.dto.CustodyChainLogResponse;
import com.silverescort.custody.dto.CustodyChainVerifyResponse;
import com.silverescort.custody.dto.CustodyItemResponse;
import com.silverescort.custody.dto.RegisterCustodyItemRequest;
import com.silverescort.custody.dto.RequestReturnRequest;
import com.silverescort.custody.mapper.CustodyAtomicMapper;
import com.silverescort.domain.entity.CustodyItemEntity;
import com.silverescort.domain.entity.EscortOrderEntity;
import com.silverescort.domain.enums.CustodyChainAction;
import com.silverescort.domain.enums.CustodyItemStatus;
import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.mapper.CustodyItemMapper;
import com.silverescort.spi.AuditLogWriter;
import com.silverescort.spi.OrderProgressEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class CustodyService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final long CODE_EXPIRATION_MINUTES = 30L;
    private static final Set<OrderStatus> REGISTERABLE_ORDER_STATUSES = EnumSet.of(
            OrderStatus.ACCEPTED,
            OrderStatus.ARRIVED,
            OrderStatus.IN_SERVICE
    );

    private final CustodyItemMapper custodyItemMapper;
    private final CustodyAtomicMapper custodyAtomicMapper;
    private final CustodyChainService custodyChainService;
    private final OrderAccessHelper orderAccessHelper;
    private final AuditLogWriter auditLogWriter;
    private final OrderProgressEventPublisher orderProgressEventPublisher;

    private final com.silverescort.security.RateLimitService limits;

    public CustodyService(
            com.silverescort.security.RateLimitService limits,
            CustodyItemMapper custodyItemMapper,
            CustodyAtomicMapper custodyAtomicMapper,
            CustodyChainService custodyChainService,
            OrderAccessHelper orderAccessHelper,
            AuditLogWriter auditLogWriter,
            OrderProgressEventPublisher orderProgressEventPublisher
    ) {
        this.limits = limits;
        this.custodyItemMapper = custodyItemMapper;
        this.custodyAtomicMapper = custodyAtomicMapper;
        this.custodyChainService = custodyChainService;
        this.orderAccessHelper = orderAccessHelper;
        this.auditLogWriter = auditLogWriter;
        this.orderProgressEventPublisher = orderProgressEventPublisher;
    }

    @Transactional
    public CustodyItemResponse registerItem(
            Long orderId,
            RegisterCustodyItemRequest request,
            AuthUser user
    ) {
        EscortOrderEntity order = orderAccessHelper.requireOrderAssignedEscort(orderId, user);
        if (!REGISTERABLE_ORDER_STATUSES.contains(order.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "当前订单状态不允许登记托管物件");
        }
        if (request == null || request.itemType() == null || request.itemName() == null || request.itemName().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "物件类型和名称不能为空");
        }

        LocalDateTime now = LocalDateTime.now();
        String handoverCode = generateSixDigitCode();
        String itemName = request.itemName().trim();
        String photoUrl = trimToNull(request.handoverPhotoUrl());
        String photoSha256 = CustodyChainService.normalizeAndValidatePhotoSha256(request.handoverPhotoSha256());

        CustodyItemEntity entity = new CustodyItemEntity();
        entity.setOrderId(orderId);
        entity.setItemType(request.itemType());
        entity.setItemName(itemName);
        entity.setDescription(trimToNull(request.description()));
        entity.setStatus(CustodyItemStatus.PENDING_HANDOVER);
        entity.setHandoverCode(handoverCode);
        entity.setHandoverCodeExpiresAt(now.plusMinutes(CODE_EXPIRATION_MINUTES));
        entity.setHandoverPhotoUrl(photoUrl);
        entity.setHandoverPhotoSha256(photoSha256);
        entity.setVersion(0);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        custodyItemMapper.insert(entity);

        String summary = "action=" + CustodyChainAction.CREATED.name()
                + ",itemType=" + entity.getItemType().name()
                + ",itemName=" + itemName;
        custodyChainService.appendBlock(
                orderId,
                entity.getId(),
                CustodyChainAction.CREATED,
                user.userId(),
                photoSha256,
                summary
        );

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "CUSTODY_ITEM_REGISTERED",
                "CUSTODY_ITEM",
                String.valueOf(entity.getId()),
                "orderId=" + orderId + ",itemType=" + entity.getItemType().name() + ",itemName=" + itemName
        );

        CustodyItemResponse response = CustodyItemResponse.from(entity);
        orderProgressEventPublisher.publish(
                orderId,
                "CUSTODY_EVENT",
                Map.of("action", CustodyChainAction.CREATED.name(), "item", response)
        );
        return response;
    }

    public List<CustodyItemResponse> listItems(Long orderId, AuthUser user) {
        orderAccessHelper.requireOrderAccessible(orderId, user);
        List<CustodyItemEntity> items = custodyItemMapper.selectList(
                new LambdaQueryWrapper<CustodyItemEntity>()
                        .eq(CustodyItemEntity::getOrderId, orderId)
                        .orderByAsc(CustodyItemEntity::getId)
        );
        return items.stream().map(CustodyItemResponse::from).toList();
    }

    @Transactional
    public CustodyItemResponse reissueHandoverCode(Long orderId, Long itemId, AuthUser user) {
        EscortOrderEntity order = orderAccessHelper.requireOrderAssignedEscort(orderId, user);
        if (!REGISTERABLE_ORDER_STATUSES.contains(order.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "当前订单状态不允许重发交接核销码");
        }
        CustodyItemEntity existing = requireItemInOrder(orderId, itemId);
        if (existing.getStatus() != CustodyItemStatus.PENDING_HANDOVER) {
            throw new BizException(ErrorCode.CONFLICT, "当前物件状态不允许重发交接核销码");
        }

        LocalDateTime now = LocalDateTime.now();
        String newCode = generateDistinctSixDigitCode(existing.getHandoverCode());
        int affected = custodyAtomicMapper.reissueHandoverCodeAtomically(
                itemId,
                orderId,
                newCode,
                now.plusMinutes(CODE_EXPIRATION_MINUTES),
                now,
                existing.getVersion()
        );
        if (affected != 1) {
            throw new BizException(ErrorCode.CONFLICT, "物件状态已变更，请刷新后重试");
        }

        CustodyItemEntity updated = custodyItemMapper.selectById(itemId);
        String summary = "action=" + CustodyChainAction.HANDOVER_CODE_ISSUED.name()
                + ",itemName=" + updated.getItemName();
        custodyChainService.appendBlock(
                orderId,
                itemId,
                CustodyChainAction.HANDOVER_CODE_ISSUED,
                user.userId(),
                updated.getHandoverPhotoSha256(),
                summary
        );

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "CUSTODY_HANDOVER_CODE_ISSUED",
                "CUSTODY_ITEM",
                String.valueOf(itemId),
                "orderId=" + orderId + ",itemName=" + updated.getItemName()
        );

        CustodyItemResponse response = CustodyItemResponse.from(updated);
        orderProgressEventPublisher.publish(
                orderId,
                "CUSTODY_EVENT",
                Map.of("action", CustodyChainAction.HANDOVER_CODE_ISSUED.name(), "item", response)
        );
        return response;
    }

    @Transactional
    public CustodyItemResponse confirmHandover(
            Long orderId,
            Long itemId,
            ConfirmHandoverRequest request,
            AuthUser user
    ) {
        orderAccessHelper.requireOrderFamilyOwner(orderId, user);
        CustodyItemEntity existing = requireItemInOrder(orderId, itemId);
        if (request == null || request.handoverCode() == null || request.handoverCode().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "交接核销码不能为空");
        }

        LocalDateTime now = LocalDateTime.now();
        String photoUrl = trimToNull(request.photoUrl());
        String photoSha256 = CustodyChainService.normalizeAndValidatePhotoSha256(request.photoSha256());
        String identity = orderId + ":" + itemId + ":" + user.userId();
        limits.check("custody", identity);
        int affected = custodyAtomicMapper.confirmHandoverAtomically(
                itemId,
                orderId,
                request.handoverCode().trim(),
                user.userId(),
                now,
                photoUrl,
                photoSha256,
                existing.getVersion()
        );
        if (affected != 1) {
            if (requireItemInOrder(orderId, itemId).getStatus() == CustodyItemStatus.PENDING_HANDOVER) limits.failed("custody", identity);
            throw new BizException(ErrorCode.CODE_INVALID_OR_EXPIRED, "交接核销码无效、已被核销或已过期");
        }

        limits.success("custody", identity);
        CustodyItemEntity updated = custodyItemMapper.selectById(itemId);
        String summary = "action=" + CustodyChainAction.HANDOVER_CONFIRMED.name()
                + ",itemName=" + updated.getItemName()
                + ",confirmedBy=" + user.userId();
        custodyChainService.appendBlock(
                orderId,
                itemId,
                CustodyChainAction.HANDOVER_CONFIRMED,
                user.userId(),
                updated.getHandoverPhotoSha256(),
                summary
        );

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "CUSTODY_HANDOVER_CONFIRMED",
                "CUSTODY_ITEM",
                String.valueOf(itemId),
                "orderId=" + orderId + ",itemName=" + updated.getItemName()
        );

        CustodyItemResponse response = CustodyItemResponse.from(updated);
        orderProgressEventPublisher.publish(
                orderId,
                "CUSTODY_EVENT",
                Map.of("action", CustodyChainAction.HANDOVER_CONFIRMED.name(), "item", response)
        );
        return response;
    }

    @Transactional
    public CustodyItemResponse requestReturn(
            Long orderId,
            Long itemId,
            RequestReturnRequest request,
            AuthUser user
    ) {
        orderAccessHelper.requireOrderAssignedEscort(orderId, user);
        CustodyItemEntity existing = requireItemInOrder(orderId, itemId);

        LocalDateTime now = LocalDateTime.now();
        String returnCode = generateSixDigitCode();
        String photoUrl = request == null ? null : trimToNull(request.photoUrl());
        String photoSha256 = request == null ? null : CustodyChainService.normalizeAndValidatePhotoSha256(request.photoSha256());
        int affected = custodyAtomicMapper.requestReturnAtomically(
                itemId,
                orderId,
                returnCode,
                now.plusMinutes(CODE_EXPIRATION_MINUTES),
                photoUrl,
                photoSha256,
                now,
                existing.getVersion()
        );
        if (affected != 1) {
            throw new BizException(ErrorCode.CONFLICT, "物件当前状态不支持发起归还");
        }

        CustodyItemEntity updated = custodyItemMapper.selectById(itemId);
        String summary = "action=" + CustodyChainAction.RETURN_CODE_ISSUED.name()
                + ",itemName=" + updated.getItemName();
        custodyChainService.appendBlock(
                orderId,
                itemId,
                CustodyChainAction.RETURN_CODE_ISSUED,
                user.userId(),
                updated.getReturnPhotoSha256(),
                summary
        );

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "CUSTODY_RETURN_REQUESTED",
                "CUSTODY_ITEM",
                String.valueOf(itemId),
                "orderId=" + orderId + ",itemName=" + updated.getItemName()
        );

        CustodyItemResponse response = CustodyItemResponse.from(updated);
        orderProgressEventPublisher.publish(
                orderId,
                "CUSTODY_EVENT",
                Map.of("action", CustodyChainAction.RETURN_CODE_ISSUED.name(), "item", response)
        );
        return response;
    }

    @Transactional
    public CustodyItemResponse confirmReturn(
            Long orderId,
            Long itemId,
            ConfirmReturnRequest request,
            AuthUser user
    ) {
        orderAccessHelper.requireOrderFamilyOwner(orderId, user);
        CustodyItemEntity existing = requireItemInOrder(orderId, itemId);
        if (request == null || request.returnCode() == null || request.returnCode().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "归还核销码不能为空");
        }

        LocalDateTime now = LocalDateTime.now();
        String photoUrl = trimToNull(request.photoUrl());
        String photoSha256 = CustodyChainService.normalizeAndValidatePhotoSha256(request.photoSha256());
        String identity = orderId + ":" + itemId + ":" + user.userId();
        limits.check("custody", identity);
        int affected = custodyAtomicMapper.confirmReturnAtomically(
                itemId,
                orderId,
                request.returnCode().trim(),
                user.userId(),
                now,
                photoUrl,
                photoSha256,
                existing.getVersion()
        );
        if (affected != 1) {
            if (requireItemInOrder(orderId, itemId).getStatus() == CustodyItemStatus.IN_CUSTODY) limits.failed("custody", identity);
            throw new BizException(ErrorCode.CODE_INVALID_OR_EXPIRED, "归还核销码无效、已被核销或已过期");
        }

        limits.success("custody", identity);
        CustodyItemEntity updated = custodyItemMapper.selectById(itemId);
        String summary = "action=" + CustodyChainAction.RETURN_CONFIRMED.name()
                + ",itemName=" + updated.getItemName()
                + ",confirmedBy=" + user.userId();
        custodyChainService.appendBlock(
                orderId,
                itemId,
                CustodyChainAction.RETURN_CONFIRMED,
                user.userId(),
                updated.getReturnPhotoSha256(),
                summary
        );

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "CUSTODY_RETURN_CONFIRMED",
                "CUSTODY_ITEM",
                String.valueOf(itemId),
                "orderId=" + orderId + ",itemName=" + updated.getItemName()
        );

        CustodyItemResponse response = CustodyItemResponse.from(updated);
        orderProgressEventPublisher.publish(
                orderId,
                "CUSTODY_EVENT",
                Map.of("action", CustodyChainAction.RETURN_CONFIRMED.name(), "item", response)
        );
        return response;
    }

    public List<CustodyChainLogResponse> listChain(Long orderId, AuthUser user) {
        orderAccessHelper.requireOrderAccessible(orderId, user);
        return custodyChainService.listChain(orderId);
    }

    public CustodyChainVerifyResponse verifyChain(Long orderId, AuthUser user) {
        orderAccessHelper.requireOrderAccessible(orderId, user);
        return custodyChainService.verifyChain(orderId);
    }

    private CustodyItemEntity requireItemInOrder(Long orderId, Long itemId) {
        if (itemId == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "托管物件 ID 不能为空");
        }
        CustodyItemEntity item = custodyItemMapper.selectById(itemId);
        if (item == null || !Objects.equals(item.getOrderId(), orderId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "托管物件不存在");
        }
        return item;
    }

    private String generateSixDigitCode() {
        return String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
    }

    private String generateDistinctSixDigitCode(String previousCode) {
        String candidate = generateSixDigitCode();
        while (Objects.equals(candidate, previousCode)) {
            candidate = generateSixDigitCode();
        }
        return candidate;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
