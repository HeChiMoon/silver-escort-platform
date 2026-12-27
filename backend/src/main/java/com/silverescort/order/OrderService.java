package com.silverescort.order;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.OrderAccessHelper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.MaskingUtils;
import com.silverescort.common.PageResponse;
import com.silverescort.domain.entity.ElderProfileEntity;
import com.silverescort.domain.entity.EscortOrderEntity;
import com.silverescort.domain.entity.EscortProfileEntity;
import com.silverescort.domain.entity.OrderMilestoneEntity;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.enums.MilestoneType;
import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.ElderProfileMapper;
import com.silverescort.domain.mapper.EscortOrderMapper;
import com.silverescort.domain.mapper.EscortProfileMapper;
import com.silverescort.domain.mapper.OrderMilestoneMapper;
import com.silverescort.domain.mapper.UserMapper;
import com.silverescort.order.dto.ArbitrateOrderRequest;
import com.silverescort.order.dto.CancelOrderRequest;
import com.silverescort.order.dto.CreateOrderRequest;
import com.silverescort.order.dto.DisputeOrderRequest;
import com.silverescort.order.dto.IncrementalMilestonesResponse;
import com.silverescort.order.dto.MilestoneResponse;
import com.silverescort.order.dto.OrderDetailResponse;
import com.silverescort.order.dto.OrderHallItemResponse;
import com.silverescort.order.dto.OrderSummaryResponse;
import com.silverescort.order.dto.RateOrderRequest;
import com.silverescort.order.dto.RecordMilestoneRequest;
import com.silverescort.order.mapper.OrderAtomicMapper;
import com.silverescort.spi.AuditLogWriter;
import com.silverescort.spi.CustodyCompletionGuard;
import com.silverescort.spi.IdempotencyExecutor;
import com.silverescort.spi.OrderProgressEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class OrderService {

    private static final DateTimeFormatter ORDER_NO_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final BigDecimal ZERO_AMOUNT = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final EscortOrderMapper escortOrderMapper;
    private final OrderMilestoneMapper orderMilestoneMapper;
    private final ElderProfileMapper elderProfileMapper;
    private final EscortProfileMapper escortProfileMapper;
    private final UserMapper userMapper;
    private final OrderAtomicMapper orderAtomicMapper;
    private final OrderAccessHelper orderAccessHelper;
    private final CustodyCompletionGuard custodyCompletionGuard;
    private final AuditLogWriter auditLogWriter;
    private final IdempotencyExecutor idempotencyExecutor;
    private final OrderProgressEventPublisher orderProgressEventPublisher;
    private final TransactionTemplate transactionTemplate;

    public OrderService(
            EscortOrderMapper escortOrderMapper,
            OrderMilestoneMapper orderMilestoneMapper,
            ElderProfileMapper elderProfileMapper,
            EscortProfileMapper escortProfileMapper,
            UserMapper userMapper,
            OrderAtomicMapper orderAtomicMapper,
            OrderAccessHelper orderAccessHelper,
            CustodyCompletionGuard custodyCompletionGuard,
            AuditLogWriter auditLogWriter,
            IdempotencyExecutor idempotencyExecutor,
            OrderProgressEventPublisher orderProgressEventPublisher,
            PlatformTransactionManager transactionManager
    ) {
        this.escortOrderMapper = escortOrderMapper;
        this.orderMilestoneMapper = orderMilestoneMapper;
        this.elderProfileMapper = elderProfileMapper;
        this.escortProfileMapper = escortProfileMapper;
        this.userMapper = userMapper;
        this.orderAtomicMapper = orderAtomicMapper;
        this.orderAccessHelper = orderAccessHelper;
        this.custodyCompletionGuard = custodyCompletionGuard;
        this.auditLogWriter = auditLogWriter;
        this.idempotencyExecutor = idempotencyExecutor;
        this.orderProgressEventPublisher = orderProgressEventPublisher;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public OrderDetailResponse createOrder(AuthUser user, CreateOrderRequest request, String idempotencyKey) {
        if (user == null || user.role() != UserRole.FAMILY) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅家属账号可发起陪诊下单");
        }
        return idempotencyExecutor.execute(
                user.userId(),
                "/api/v1/orders",
                idempotencyKey,
                request,
                OrderDetailResponse.class,
                () -> transactionTemplate.execute(status -> createOrderTransactional(user, request))
        );
    }

    private OrderDetailResponse createOrderTransactional(AuthUser user, CreateOrderRequest request) {
        ElderProfileEntity elder = elderProfileMapper.selectById(request.elderId());
        if (elder == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "老人照护档案不存在");
        }
        if (!Objects.equals(elder.getFamilyUserId(), user.userId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权使用他人名下的老人档案下单");
        }

        LocalDateTime now = LocalDateTime.now();
        BigDecimal baseAmount = request.packageType().getBasePrice().setScale(2, RoundingMode.HALF_UP);

        EscortOrderEntity order = new EscortOrderEntity();
        order.setOrderNo(generateOrderNo(now));
        order.setFamilyUserId(user.userId());
        order.setElderId(elder.getId());
        order.setHospitalName(request.hospitalName().trim());
        order.setHospitalCampus(trimToNull(request.hospitalCampus()));
        order.setDepartmentName(request.departmentName().trim());
        order.setPackageType(request.packageType());
        order.setAppointmentTime(request.appointmentTime());
        order.setServiceNote(trimToNull(request.serviceNote()));
        order.setBaseAmount(baseAmount);
        order.setExtraAmount(ZERO_AMOUNT);
        order.setTotalAmount(baseAmount);
        order.setStatus(OrderStatus.PENDING);
        order.setVersion(0);
        order.setCreatedAt(now);
        order.setUpdatedAt(now);

        escortOrderMapper.insert(order);

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "ORDER_CREATED",
                "ORDER",
                String.valueOf(order.getId()),
                "orderNo=" + order.getOrderNo() + ",package=" + order.getPackageType().name() + ",amount=" + order.getTotalAmount()
        );

        return buildOrderDetail(order, user, elder, List.of());
    }

    public PageResponse<OrderHallItemResponse> listOrderHall(AuthUser user, int page, int size) {
        orderAccessHelper.requireApprovedEscort(user);
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));

        Page<EscortOrderEntity> pageResult = escortOrderMapper.selectPage(
                new Page<>(safePage, safeSize),
                new LambdaQueryWrapper<EscortOrderEntity>()
                        .eq(EscortOrderEntity::getStatus, OrderStatus.PENDING)
                        .isNull(EscortOrderEntity::getEscortUserId)
                        .orderByAsc(EscortOrderEntity::getAppointmentTime)
                        .orderByAsc(EscortOrderEntity::getId)
        );

        List<EscortOrderEntity> orders = pageResult.getRecords();
        Map<Long, ElderProfileEntity> elderMap = loadEldersByIds(orders);

        List<OrderHallItemResponse> items = orders.stream()
                .map(order -> toHallItemResponse(order, elderMap.get(order.getElderId())))
                .toList();

        return PageResponse.of(items, pageResult.getTotal(), pageResult.getCurrent(), pageResult.getSize());
    }

    @Transactional
    public OrderDetailResponse grabOrder(Long orderId, AuthUser user) {
        orderAccessHelper.requireApprovedEscort(user);
        EscortOrderEntity order = orderAccessHelper.requireOrderExists(orderId);
        if (order.getStatus() != OrderStatus.PENDING || order.getEscortUserId() != null) {
            throw new BizException(ErrorCode.ORDER_ALREADY_TAKEN);
        }
        OrderStateMachine.assertTransition(order.getStatus(), OrderStatus.ACCEPTED);

        LocalDateTime now = LocalDateTime.now();
        int affected = orderAtomicMapper.grabOrderAtomically(orderId, user.userId(), order.getVersion(), now);
        if (affected != 1) {
            throw new BizException(ErrorCode.ORDER_ALREADY_TAKEN);
        }

        EscortOrderEntity updated = orderAccessHelper.requireOrderExists(orderId);
        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "ORDER_GRABBED",
                "ORDER",
                String.valueOf(orderId),
                "orderNo=" + updated.getOrderNo() + ",version=" + updated.getVersion()
        );

        OrderDetailResponse detail = buildOrderDetail(updated, user);
        publishEventAfterCommit(
                orderId,
                OrderProgressSseService.EVENT_ORDER_GRABBED,
                buildStatusEventPayload(updated, user.userId())
        );
        return detail;
    }

    public PageResponse<OrderSummaryResponse> listOrders(AuthUser user, OrderStatus status, int page, int size) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));

        LambdaQueryWrapper<EscortOrderEntity> wrapper = new LambdaQueryWrapper<>();
        if (user.role() == UserRole.FAMILY) {
            wrapper.eq(EscortOrderEntity::getFamilyUserId, user.userId());
        } else if (user.role() == UserRole.ESCORT) {
            wrapper.eq(EscortOrderEntity::getEscortUserId, user.userId());
        } else if (user.role() != UserRole.ADMIN) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        if (status != null) {
            wrapper.eq(EscortOrderEntity::getStatus, status);
        }
        wrapper.orderByDesc(EscortOrderEntity::getCreatedAt)
                .orderByDesc(EscortOrderEntity::getId);

        Page<EscortOrderEntity> pageResult = escortOrderMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        List<EscortOrderEntity> orders = pageResult.getRecords();
        Map<Long, ElderProfileEntity> elderMap = loadEldersByIds(orders);
        Map<Long, UserEntity> escortUserMap = loadUsersByIds(
                orders.stream().map(EscortOrderEntity::getEscortUserId).filter(Objects::nonNull).toList()
        );

        List<OrderSummaryResponse> summaries = orders.stream()
                .map(order -> toSummaryResponse(
                        order,
                        elderMap.get(order.getElderId()),
                        escortUserMap.get(order.getEscortUserId())
                ))
                .toList();

        return PageResponse.of(summaries, pageResult.getTotal(), pageResult.getCurrent(), pageResult.getSize());
    }

    public OrderDetailResponse getOrderDetail(Long orderId, AuthUser user) {
        EscortOrderEntity order = orderAccessHelper.requireOrderAccessible(orderId, user);
        return buildOrderDetail(order, user);
    }

    @Transactional
    public MilestoneResponse recordMilestone(Long orderId, AuthUser user, RecordMilestoneRequest request) {
        EscortOrderEntity order = orderAccessHelper.requireOrderAssignedEscort(orderId, user);
        MilestoneType type = request.milestoneType();

        Long existingCount = orderMilestoneMapper.selectCount(
                new LambdaQueryWrapper<OrderMilestoneEntity>()
                        .eq(OrderMilestoneEntity::getOrderId, orderId)
                        .eq(OrderMilestoneEntity::getMilestoneType, type)
        );
        if (existingCount != null && existingCount > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该履约节点已打卡，禁止重复提交");
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime occurredAt = request.occurredAt() != null ? request.occurredAt() : now;

        switch (type) {
            case ARRIVED -> {
                if (order.getStatus() != OrderStatus.ACCEPTED) {
                    throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "仅已接单状态的订单可打卡到院签到");
                }
                OrderStateMachine.assertTransition(order.getStatus(), OrderStatus.ARRIVED);
                order.setStatus(OrderStatus.ARRIVED);
                order.setArrivedAt(occurredAt);
            }
            case ELDER_MET -> {
                if (order.getStatus() != OrderStatus.ARRIVED) {
                    throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "仅已到院状态的订单可打卡接到老人");
                }
                OrderStateMachine.assertTransition(order.getStatus(), OrderStatus.IN_SERVICE);
                order.setStatus(OrderStatus.IN_SERVICE);
                order.setStartedAt(occurredAt);
            }
            case REGISTERED, EXAM_ASSIST, PHARMACY_DONE, ESCORT_FINISHED -> {
                if (order.getStatus() != OrderStatus.IN_SERVICE) {
                    throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "仅服务中状态的订单可记录该履约节点");
                }
                Long elderMetCount = orderMilestoneMapper.selectCount(
                        new LambdaQueryWrapper<OrderMilestoneEntity>()
                                .eq(OrderMilestoneEntity::getOrderId, orderId)
                                .eq(OrderMilestoneEntity::getMilestoneType, MilestoneType.ELDER_MET)
                );
                if (elderMetCount == null || elderMetCount == 0) {
                    throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "请先完成接到老人打卡后再记录后续节点");
                }
            }
        }

        OrderMilestoneEntity milestone = new OrderMilestoneEntity();
        milestone.setOrderId(orderId);
        milestone.setMilestoneType(type);
        milestone.setActorUserId(user.userId());
        milestone.setPhotoUrl(trimToNull(request.photoUrl()));
        milestone.setPhotoSha256(trimToNull(request.photoSha256()));
        milestone.setRemark(trimToNull(request.remark()));
        milestone.setOccurredAt(occurredAt);
        milestone.setCreatedAt(now);

        try {
            orderMilestoneMapper.insert(milestone);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.CONFLICT, "该履约节点已打卡，禁止重复提交");
        }

        order.setUpdatedAt(now);
        assertOrderOptimisticUpdate(order);

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "ORDER_MILESTONE_RECORDED",
                "ORDER",
                String.valueOf(orderId),
                "milestone=" + type.name() + ",orderStatus=" + order.getStatus().name() + ",milestoneId=" + milestone.getId()
        );

        MilestoneResponse response = toMilestoneResponse(milestone, user.displayName());
        Map<String, Object> eventPayload = new LinkedHashMap<>();
        eventPayload.put("orderId", orderId);
        eventPayload.put("orderStatus", order.getStatus());
        eventPayload.put("version", order.getVersion());
        eventPayload.put("milestone", response);
        publishEventAfterCommit(orderId, OrderProgressSseService.EVENT_MILESTONE_RECORDED, eventPayload);
        return response;
    }

    public IncrementalMilestonesResponse listIncrementalMilestones(Long orderId, Long afterId, AuthUser user) {
        EscortOrderEntity order = orderAccessHelper.requireOrderAccessible(orderId, user);
        long cursor = (afterId == null || afterId < 0L) ? 0L : afterId;

        List<OrderMilestoneEntity> newerMilestones = orderMilestoneMapper.selectList(
                new LambdaQueryWrapper<OrderMilestoneEntity>()
                        .eq(OrderMilestoneEntity::getOrderId, orderId)
                        .gt(OrderMilestoneEntity::getId, cursor)
                        .orderByAsc(OrderMilestoneEntity::getId)
        );

        long latestId;
        if (!newerMilestones.isEmpty()) {
            latestId = newerMilestones.get(newerMilestones.size() - 1).getId();
        } else {
            OrderMilestoneEntity latest = orderMilestoneMapper.selectOne(
                    new LambdaQueryWrapper<OrderMilestoneEntity>()
                            .eq(OrderMilestoneEntity::getOrderId, orderId)
                            .orderByDesc(OrderMilestoneEntity::getId)
                            .last("LIMIT 1")
            );
            latestId = latest == null ? 0L : latest.getId();
        }

        List<MilestoneResponse> milestoneResponses = toMilestoneResponses(newerMilestones);
        return new IncrementalMilestonesResponse(orderId, order.getStatus(), latestId, false, milestoneResponses);
    }

    @Transactional
    public OrderDetailResponse completeOrder(Long orderId, AuthUser user) {
        EscortOrderEntity order = requireParticipantForOrder(orderId, user, "仅承接陪诊员或下单家属可确认完成订单");
        OrderStateMachine.assertTransition(order.getStatus(), OrderStatus.COMPLETED);
        custodyCompletionGuard.assertOrderCanComplete(orderId);

        LocalDateTime now = LocalDateTime.now();
        order.setStatus(OrderStatus.COMPLETED);
        order.setCompletedAt(now);
        order.setUpdatedAt(now);
        assertOrderOptimisticUpdate(order);

        if (order.getEscortUserId() != null) {
            orderAtomicMapper.incrementEscortCompletedOrders(order.getEscortUserId(), now);
        }

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "ORDER_COMPLETED",
                "ORDER",
                String.valueOf(orderId),
                "orderNo=" + order.getOrderNo() + ",version=" + order.getVersion()
        );

        OrderDetailResponse detail = buildOrderDetail(order, user);
        publishEventAfterCommit(
                orderId,
                OrderProgressSseService.EVENT_ORDER_STATUS_CHANGED,
                buildStatusEventPayload(order, user.userId())
        );
        return detail;
    }

    @Transactional
    public OrderDetailResponse cancelOrder(Long orderId, AuthUser user, CancelOrderRequest request) {
        EscortOrderEntity order;
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (user.role() == UserRole.FAMILY) {
            order = orderAccessHelper.requireOrderFamilyOwner(orderId, user);
        } else if (user.role() == UserRole.ADMIN) {
            order = orderAccessHelper.requireOrderExists(orderId);
        } else {
            throw new BizException(ErrorCode.FORBIDDEN, "仅下单家属或管理员可取消订单");
        }

        if (order.getStatus() == OrderStatus.DISPUTED) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "纠纷中订单请通过管理员仲裁接口处理");
        }
        OrderStateMachine.assertTransition(order.getStatus(), OrderStatus.CANCELLED);

        LocalDateTime now = LocalDateTime.now();
        String reason = request == null ? null : trimToNull(request.reason());
        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelledAt(now);
        order.setCancelReason(reason);
        order.setUpdatedAt(now);
        assertOrderOptimisticUpdate(order);

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "ORDER_CANCELLED",
                "ORDER",
                String.valueOf(orderId),
                "orderNo=" + order.getOrderNo() + ",reason=" + (reason == null ? "" : reason)
        );

        OrderDetailResponse detail = buildOrderDetail(order, user);
        publishEventAfterCommit(
                orderId,
                OrderProgressSseService.EVENT_ORDER_STATUS_CHANGED,
                buildStatusEventPayload(order, user.userId())
        );
        return detail;
    }

    @Transactional
    public OrderDetailResponse rateOrder(Long orderId, AuthUser user, RateOrderRequest request) {
        EscortOrderEntity order = orderAccessHelper.requireOrderFamilyOwner(orderId, user);
        if (order.getStatus() != OrderStatus.COMPLETED) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "仅已完成的订单可评价");
        }
        if (order.getRatingScore() != null || order.getRatedAt() != null) {
            throw new BizException(ErrorCode.CONFLICT, "该订单已完成评价，请勿重复提交");
        }

        LocalDateTime now = LocalDateTime.now();
        order.setRatingScore(request.score());
        order.setRatingComment(trimToNull(request.comment()));
        order.setRatedAt(now);
        order.setUpdatedAt(now);
        assertOrderOptimisticUpdate(order);

        if (order.getEscortUserId() != null) {
            EscortProfileEntity profile = orderAtomicMapper.lockEscortProfileForUpdate(order.getEscortUserId());
            if (profile != null) {
                int currentCount = profile.getRatingCount() == null ? 0 : profile.getRatingCount();
                BigDecimal currentAvg = profile.getRatingAvg() == null ? BigDecimal.ZERO : profile.getRatingAvg();
                int nextCount = currentCount + 1;
                BigDecimal nextAvg = currentAvg
                        .multiply(BigDecimal.valueOf(currentCount))
                        .add(BigDecimal.valueOf(request.score()))
                        .divide(BigDecimal.valueOf(nextCount), 2, RoundingMode.HALF_UP);
                int affected = orderAtomicMapper.updateEscortRatingAtomically(
                        order.getEscortUserId(),
                        nextAvg,
                        nextCount,
                        currentCount,
                        now
                );
                if (affected != 1) {
                    throw new BizException(ErrorCode.CONFLICT, "陪诊员评分并发更新冲突，请重试");
                }
            }
        }

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "ORDER_RATED",
                "ORDER",
                String.valueOf(orderId),
                "orderNo=" + order.getOrderNo() + ",score=" + request.score()
        );

        OrderDetailResponse detail = buildOrderDetail(order, user);
        Map<String, Object> eventPayload = buildStatusEventPayload(order, user.userId());
        eventPayload.put("ratingScore", order.getRatingScore());
        publishEventAfterCommit(orderId, OrderProgressSseService.EVENT_ORDER_RATED, eventPayload);
        return detail;
    }

    @Transactional
    public OrderDetailResponse disputeOrder(Long orderId, AuthUser user, DisputeOrderRequest request) {
        EscortOrderEntity order = requireParticipantForOrder(orderId, user, "仅下单家属或承接陪诊员可发起纠纷申诉");
        OrderStateMachine.assertTransition(order.getStatus(), OrderStatus.DISPUTED);

        LocalDateTime now = LocalDateTime.now();
        String reason = request.reason().trim();
        order.setStatus(OrderStatus.DISPUTED);
        order.setDisputeReason(reason);
        order.setUpdatedAt(now);
        assertOrderOptimisticUpdate(order);

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "ORDER_DISPUTED",
                "ORDER",
                String.valueOf(orderId),
                "orderNo=" + order.getOrderNo() + ",reason=" + reason
        );

        OrderDetailResponse detail = buildOrderDetail(order, user);
        publishEventAfterCommit(
                orderId,
                OrderProgressSseService.EVENT_ORDER_STATUS_CHANGED,
                buildStatusEventPayload(order, user.userId())
        );
        return detail;
    }

    @Transactional
    public OrderDetailResponse arbitrateOrder(Long orderId, AuthUser user, ArbitrateOrderRequest request) {
        orderAccessHelper.requireAdmin(user);
        EscortOrderEntity order = orderAccessHelper.requireOrderExists(orderId);
        if (order.getStatus() != OrderStatus.DISPUTED) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "仅纠纷中状态的订单可执行管理员仲裁");
        }
        OrderStatus targetStatus = request.targetStatus();
        if (targetStatus != OrderStatus.COMPLETED && targetStatus != OrderStatus.CANCELLED) {
            throw new BizException(ErrorCode.INVALID_STATE_TRANSITION, "仲裁目标状态仅支持 COMPLETED 或 CANCELLED");
        }
        OrderStateMachine.assertTransition(order.getStatus(), targetStatus);

        boolean forceClose = Boolean.TRUE.equals(request.forceClose());
        long unreturnedCustodyCount = 0L;
        LocalDateTime now = LocalDateTime.now();
        String resolution = request.resolution().trim();

        if (targetStatus == OrderStatus.COMPLETED) {
            if (!forceClose) {
                custodyCompletionGuard.assertOrderCanComplete(orderId);
            } else {
                unreturnedCustodyCount = custodyCompletionGuard.countUnreturnedItems(orderId);
            }
            order.setCompletedAt(now);
        } else {
            order.setCancelledAt(now);
            if (order.getCancelReason() == null) {
                order.setCancelReason(resolution);
            }
        }

        order.setStatus(targetStatus);
        order.setDisputeResolution(resolution);
        order.setUpdatedAt(now);
        assertOrderOptimisticUpdate(order);

        if (targetStatus == OrderStatus.COMPLETED && order.getEscortUserId() != null) {
            orderAtomicMapper.incrementEscortCompletedOrders(order.getEscortUserId(), now);
        }

        auditLogWriter.record(
                user.userId(),
                user.role().name(),
                "ORDER_ARBITRATED",
                "ORDER",
                String.valueOf(orderId),
                "orderNo=" + order.getOrderNo()
                        + ",targetStatus=" + targetStatus.name()
                        + ",forceClose=" + forceClose
                        + ",unreturnedCustody=" + unreturnedCustodyCount
                        + ",resolution=" + resolution
        );

        OrderDetailResponse detail = buildOrderDetail(order, user);
        publishEventAfterCommit(
                orderId,
                OrderProgressSseService.EVENT_ORDER_STATUS_CHANGED,
                buildStatusEventPayload(order, user.userId())
        );
        return detail;
    }

    private EscortOrderEntity requireParticipantForOrder(Long orderId, AuthUser user, String forbiddenMessage) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (user.role() == UserRole.FAMILY) {
            return orderAccessHelper.requireOrderFamilyOwner(orderId, user);
        }
        if (user.role() == UserRole.ESCORT) {
            return orderAccessHelper.requireOrderAssignedEscort(orderId, user);
        }
        throw new BizException(ErrorCode.FORBIDDEN, forbiddenMessage);
    }

    private void assertOrderOptimisticUpdate(EscortOrderEntity order) {
        int updated = escortOrderMapper.updateById(order);
        if (updated != 1) {
            throw new BizException(ErrorCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }
    }

    private OrderDetailResponse buildOrderDetail(EscortOrderEntity order, AuthUser viewer) {
        ElderProfileEntity elder = elderProfileMapper.selectById(order.getElderId());
        List<OrderMilestoneEntity> milestones = orderMilestoneMapper.selectList(
                new LambdaQueryWrapper<OrderMilestoneEntity>()
                        .eq(OrderMilestoneEntity::getOrderId, order.getId())
                        .orderByAsc(OrderMilestoneEntity::getId)
        );
        return buildOrderDetail(order, viewer, elder, toMilestoneResponses(milestones));
    }

    private OrderDetailResponse buildOrderDetail(
            EscortOrderEntity order,
            AuthUser viewer,
            ElderProfileEntity elder,
            List<MilestoneResponse> milestones
    ) {
        UserEntity familyUser = userMapper.selectById(order.getFamilyUserId());
        UserEntity escortUser = order.getEscortUserId() == null ? null : userMapper.selectById(order.getEscortUserId());
        EscortProfileEntity escortProfile = order.getEscortUserId() == null
                ? null
                : escortProfileMapper.selectOne(
                        new LambdaQueryWrapper<EscortProfileEntity>()
                                .eq(EscortProfileEntity::getUserId, order.getEscortUserId())
                );

        boolean isOwnerFamily = viewer != null
                && viewer.role() == UserRole.FAMILY
                && Objects.equals(order.getFamilyUserId(), viewer.userId());
        boolean isAdmin = viewer != null && viewer.role() == UserRole.ADMIN;
        boolean maskContactPhone = order.getStatus() == OrderStatus.PENDING && !isOwnerFamily && !isAdmin;

        String elderPhoneMasked = resolveMaskedPhone(elder);
        String elderPhone = elder == null
                ? null
                : (maskContactPhone ? elderPhoneMasked : elder.getPhone());
        String emergencyContactPhone = elder == null
                ? null
                : (maskContactPhone ? MaskingUtils.maskPhone(elder.getEmergencyContactPhone()) : elder.getEmergencyContactPhone());

        return new OrderDetailResponse(
                order.getId(),
                order.getOrderNo(),
                order.getFamilyUserId(),
                familyUser == null ? null : familyUser.getDisplayName(),
                order.getElderId(),
                elder == null ? null : elder.getName(),
                elder == null ? null : elder.getAge(),
                elderPhone,
                elderPhoneMasked,
                elder == null ? null : elder.getEmergencyContactName(),
                emergencyContactPhone,
                elder == null ? null : elder.getCareTags(),
                elder == null ? null : elder.getMobilityNote(),
                order.getEscortUserId(),
                escortUser == null ? null : escortUser.getDisplayName(),
                escortUser == null ? null : escortUser.getPhoneMasked(),
                escortProfile == null ? null : escortProfile.getRatingAvg(),
                escortProfile == null ? null : escortProfile.getCompletedOrders(),
                order.getHospitalName(),
                order.getHospitalCampus(),
                order.getDepartmentName(),
                order.getPackageType(),
                order.getPackageType() == null ? null : order.getPackageType().getDisplayName(),
                order.getAppointmentTime(),
                order.getServiceNote(),
                order.getBaseAmount(),
                order.getExtraAmount(),
                order.getTotalAmount(),
                order.getStatus(),
                order.getVersion(),
                order.getAcceptedAt(),
                order.getArrivedAt(),
                order.getStartedAt(),
                order.getCompletedAt(),
                order.getCancelledAt(),
                order.getCancelReason(),
                order.getRatingScore(),
                order.getRatingComment(),
                order.getRatedAt(),
                order.getDisputeReason(),
                order.getDisputeResolution(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                milestones
        );
    }

    private OrderHallItemResponse toHallItemResponse(EscortOrderEntity order, ElderProfileEntity elder) {
        return new OrderHallItemResponse(
                order.getId(),
                order.getOrderNo(),
                order.getHospitalName(),
                order.getHospitalCampus(),
                order.getDepartmentName(),
                order.getPackageType(),
                order.getPackageType() == null ? null : order.getPackageType().getDisplayName(),
                order.getBaseAmount(),
                order.getAppointmentTime(),
                order.getServiceNote(),
                order.getStatus(),
                order.getVersion(),
                resolveMaskedPhone(elder),
                elder == null ? null : elder.getAge(),
                elder == null ? null : elder.getCareTags(),
                elder == null ? null : elder.getMobilityNote(),
                order.getCreatedAt()
        );
    }

    private OrderSummaryResponse toSummaryResponse(
            EscortOrderEntity order,
            ElderProfileEntity elder,
            UserEntity escortUser
    ) {
        return new OrderSummaryResponse(
                order.getId(),
                order.getOrderNo(),
                order.getFamilyUserId(),
                order.getElderId(),
                elder == null ? null : elder.getName(),
                resolveMaskedPhone(elder),
                order.getEscortUserId(),
                escortUser == null ? null : escortUser.getDisplayName(),
                order.getHospitalName(),
                order.getHospitalCampus(),
                order.getDepartmentName(),
                order.getPackageType(),
                order.getPackageType() == null ? null : order.getPackageType().getDisplayName(),
                order.getAppointmentTime(),
                order.getBaseAmount(),
                order.getExtraAmount(),
                order.getTotalAmount(),
                order.getStatus(),
                order.getVersion(),
                order.getRatingScore(),
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }

    private List<MilestoneResponse> toMilestoneResponses(List<OrderMilestoneEntity> entities) {
        if (entities == null || entities.isEmpty()) {
            return List.of();
        }
        Map<Long, UserEntity> actorMap = loadUsersByIds(
                entities.stream().map(OrderMilestoneEntity::getActorUserId).filter(Objects::nonNull).toList()
        );
        return entities.stream()
                .map(entity -> {
                    UserEntity actor = actorMap.get(entity.getActorUserId());
                    return toMilestoneResponse(entity, actor == null ? null : actor.getDisplayName());
                })
                .toList();
    }

    private MilestoneResponse toMilestoneResponse(OrderMilestoneEntity entity, String actorDisplayName) {
        return new MilestoneResponse(
                entity.getId(),
                entity.getOrderId(),
                entity.getMilestoneType(),
                entity.getActorUserId(),
                actorDisplayName,
                entity.getPhotoUrl(),
                entity.getPhotoSha256(),
                entity.getRemark(),
                entity.getOccurredAt(),
                entity.getCreatedAt()
        );
    }

    private Map<Long, ElderProfileEntity> loadEldersByIds(List<EscortOrderEntity> orders) {
        if (orders == null || orders.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<Long> elderIds = new HashSet<>();
        for (EscortOrderEntity order : orders) {
            if (order.getElderId() != null) {
                elderIds.add(order.getElderId());
            }
        }
        if (elderIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<ElderProfileEntity> elders = elderProfileMapper.selectBatchIds(elderIds);
        Map<Long, ElderProfileEntity> map = new HashMap<>(elders.size());
        for (ElderProfileEntity elder : elders) {
            map.put(elder.getId(), elder);
        }
        return map;
    }

    private Map<Long, UserEntity> loadUsersByIds(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<Long> uniqueIds = new HashSet<>(userIds);
        List<UserEntity> users = userMapper.selectBatchIds(uniqueIds);
        Map<Long, UserEntity> map = new HashMap<>(users.size());
        for (UserEntity user : users) {
            map.put(user.getId(), user);
        }
        return map;
    }

    private String resolveMaskedPhone(ElderProfileEntity elder) {
        if (elder == null) {
            return null;
        }
        if (elder.getPhoneMasked() != null && !elder.getPhoneMasked().isBlank()) {
            return elder.getPhoneMasked();
        }
        return MaskingUtils.maskPhone(elder.getPhone());
    }

    private Map<String, Object> buildStatusEventPayload(EscortOrderEntity order, Long actorUserId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", order.getId());
        payload.put("orderNo", order.getOrderNo());
        payload.put("status", order.getStatus());
        payload.put("version", order.getVersion());
        payload.put("escortUserId", order.getEscortUserId());
        payload.put("actorUserId", actorUserId);
        payload.put("updatedAt", order.getUpdatedAt());
        return payload;
    }

    private void publishEventAfterCommit(Long orderId, String eventType, Object payload) {
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    orderProgressEventPublisher.publish(orderId, eventType, payload);
                }
            });
        } else {
            orderProgressEventPublisher.publish(orderId, eventType, payload);
        }
    }

    private String generateOrderNo(LocalDateTime now) {
        String randomSuffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        return "SEP" + ORDER_NO_TIME_FORMAT.format(now) + randomSuffix;
    }

    private String trimToNull(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
