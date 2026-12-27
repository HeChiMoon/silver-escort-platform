package com.silverescort.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.OrderAccessHelper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.PageResponse;
import com.silverescort.common.config.AppProperties;
import com.silverescort.domain.entity.OrderAlertEntity;
import com.silverescort.domain.enums.AlertStatus;
import com.silverescort.domain.enums.AlertType;
import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.mapper.OrderAlertMapper;
import com.silverescort.ops.dto.DashboardSummaryResponse;
import com.silverescort.ops.dto.HandleAlertRequest;
import com.silverescort.ops.dto.HospitalOrderCount;
import com.silverescort.ops.dto.HospitalOrderCountRow;
import com.silverescort.ops.dto.OrderAlertResponse;
import com.silverescort.ops.dto.PatrolOrderCandidate;
import com.silverescort.ops.dto.PatrolSummary;
import com.silverescort.ops.dto.StatusCountRow;
import com.silverescort.ops.mapper.OpsPatrolMapper;
import com.silverescort.spi.AuditLogWriter;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class OrderAlertService {

    private final OpsPatrolMapper opsPatrolMapper;
    private final OrderAlertMapper orderAlertMapper;
    private final AppProperties appProperties;
    private final OrderAccessHelper orderAccessHelper;
    private final AuditLogWriter auditLogWriter;

    public OrderAlertService(
            OpsPatrolMapper opsPatrolMapper,
            OrderAlertMapper orderAlertMapper,
            AppProperties appProperties,
            OrderAccessHelper orderAccessHelper,
            AuditLogWriter auditLogWriter
    ) {
        this.opsPatrolMapper = opsPatrolMapper;
        this.orderAlertMapper = orderAlertMapper;
        this.appProperties = appProperties;
        this.orderAccessHelper = orderAccessHelper;
        this.auditLogWriter = auditLogWriter;
    }

    public PatrolSummary runPatrolNow() {
        LocalDateTime now = LocalDateTime.now();
        AppProperties.Patrol patrolConfig = appProperties.getPatrol();

        LocalDateTime lateArrivalCutoff = now.minusMinutes(patrolConfig.getLateArrivalMinutes());
        List<PatrolOrderCandidate> lateCandidates = opsPatrolMapper.findLateArrivalOrders(lateArrivalCutoff);
        int lateCreated = 0;
        for (PatrolOrderCandidate candidate : lateCandidates) {
            String alertKey = AlertType.LATE_ARRIVAL.name() + ":" + candidate.getOrderId();
            String message = "订单 " + candidate.getOrderNo() + "（" + candidate.getHospitalName()
                    + "）超过预约时间 " + patrolConfig.getLateArrivalMinutes() + " 分钟仍未签到";
            if (createAlertIfAbsent(candidate.getOrderId(), AlertType.LATE_ARRIVAL, alertKey, "HIGH", message, now)) {
                lateCreated++;
            }
        }

        LocalDateTime stagnantCutoff = now.minusMinutes(patrolConfig.getMilestoneStagnantMinutes());
        List<PatrolOrderCandidate> stagnantCandidates = opsPatrolMapper.findMilestoneStagnantOrders(stagnantCutoff);
        int stagnantCreated = 0;
        for (PatrolOrderCandidate candidate : stagnantCandidates) {
            String alertKey = AlertType.MILESTONE_STAGNANT.name() + ":" + candidate.getOrderId();
            String message = "订单 " + candidate.getOrderNo() + "（" + candidate.getHospitalName()
                    + "）超过 " + patrolConfig.getMilestoneStagnantMinutes() + " 分钟无履约节点更新";
            if (createAlertIfAbsent(candidate.getOrderId(), AlertType.MILESTONE_STAGNANT, alertKey, "WARN", message, now)) {
                stagnantCreated++;
            }
        }

        LocalDateTime unreturnedCutoff = now.minusHours(patrolConfig.getUnreturnedCustodyHours());
        List<PatrolOrderCandidate> custodyCandidates = opsPatrolMapper.findUnreturnedCustodyOrders(unreturnedCutoff);
        int custodyCreated = 0;
        for (PatrolOrderCandidate candidate : custodyCandidates) {
            String alertKey = AlertType.UNRETURNED_CUSTODY.name() + ":" + candidate.getOrderId();
            long count = candidate.getUnreturnedCount() == null ? 1L : candidate.getUnreturnedCount();
            String message = "订单 " + candidate.getOrderNo() + "（" + candidate.getHospitalName()
                    + "）仍有 " + count + " 件在管医疗物件未归还";
            if (createAlertIfAbsent(candidate.getOrderId(), AlertType.UNRETURNED_CUSTODY, alertKey, "CRITICAL", message, now)) {
                custodyCreated++;
            }
        }

        return new PatrolSummary(
                lateCreated,
                stagnantCreated,
                custodyCreated,
                lateCreated + stagnantCreated + custodyCreated,
                lateCandidates.size(),
                stagnantCandidates.size(),
                custodyCandidates.size(),
                now
        );
    }

    public PatrolSummary runPatrolAsAdmin(AuthUser currentUser) {
        orderAccessHelper.requireAdmin(currentUser);
        PatrolSummary summary = runPatrolNow();
        auditLogWriter.record(
                currentUser.userId(),
                currentUser.role().name(),
                "PATROL_RUN",
                "ORDER_ALERT",
                null,
                "created=" + summary.totalCreated()
                        + ",late=" + summary.lateArrivalCreated()
                        + ",stagnant=" + summary.milestoneStagnantCreated()
                        + ",custody=" + summary.unreturnedCustodyCreated()
        );
        return summary;
    }

    public PageResponse<OrderAlertResponse> listAlerts(
            AuthUser currentUser,
            AlertStatus status,
            AlertType alertType,
            int page,
            int size
    ) {
        orderAccessHelper.requireAdmin(currentUser);
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        LambdaQueryWrapper<OrderAlertEntity> query = new LambdaQueryWrapper<OrderAlertEntity>()
                .eq(status != null, OrderAlertEntity::getStatus, status)
                .eq(alertType != null, OrderAlertEntity::getAlertType, alertType)
                .orderByDesc(OrderAlertEntity::getId);

        Page<OrderAlertEntity> result = orderAlertMapper.selectPage(new Page<>(safePage, safeSize), query);
        List<OrderAlertResponse> items = result.getRecords().stream()
                .map(this::toResponse)
                .toList();
        return PageResponse.of(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    @Transactional
    public OrderAlertResponse handleAlert(AuthUser currentUser, Long alertId, HandleAlertRequest request) {
        orderAccessHelper.requireAdmin(currentUser);
        OrderAlertEntity existing = orderAlertMapper.selectById(alertId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "异常告警记录不存在");
        }

        AlertStatus targetStatus = resolveHandleTargetStatus(request == null ? null : request.status());
        String note = request == null ? null : trimToNull(request.handledNote());
        LocalDateTime now = LocalDateTime.now();

        orderAlertMapper.update(
                null,
                new LambdaUpdateWrapper<OrderAlertEntity>()
                        .eq(OrderAlertEntity::getId, alertId)
                        .set(OrderAlertEntity::getStatus, targetStatus)
                        .set(OrderAlertEntity::getHandledBy, currentUser.userId())
                        .set(OrderAlertEntity::getHandledNote, note)
                        .set(OrderAlertEntity::getHandledAt, now)
                        .set(OrderAlertEntity::getUpdatedAt, now)
        );

        auditLogWriter.record(
                currentUser.userId(),
                currentUser.role().name(),
                "ALERT_HANDLE",
                "ORDER_ALERT",
                String.valueOf(alertId),
                "orderId=" + existing.getOrderId()
                        + ",status=" + targetStatus
                        + ",note=" + (note == null ? "" : note)
        );

        return toResponse(orderAlertMapper.selectById(alertId));
    }

    public DashboardSummaryResponse getDashboardSummary(AuthUser currentUser) {
        orderAccessHelper.requireAdmin(currentUser);

        Map<String, Long> escortCounts = new LinkedHashMap<>();
        for (EscortAuditStatus status : EscortAuditStatus.values()) {
            escortCounts.put(status.name(), 0L);
        }
        long totalEscorts = 0L;
        for (StatusCountRow row : opsPatrolMapper.countEscortsByAuditStatus()) {
            long count = row.getTotalCount() == null ? 0L : row.getTotalCount();
            if (row.getStatusKey() != null) {
                escortCounts.put(row.getStatusKey(), count);
            }
            totalEscorts += count;
        }

        Map<String, Long> orderCounts = new LinkedHashMap<>();
        for (OrderStatus status : OrderStatus.values()) {
            orderCounts.put(status.name(), 0L);
        }
        long totalOrders = 0L;
        for (StatusCountRow row : opsPatrolMapper.countOrdersByStatus()) {
            long count = row.getTotalCount() == null ? 0L : row.getTotalCount();
            if (row.getStatusKey() != null) {
                orderCounts.put(row.getStatusKey(), count);
            }
            totalOrders += count;
        }

        long openAlertsCount = opsPatrolMapper.countOpenAlerts();
        long unreturnedCustodyCount = opsPatrolMapper.countUnreturnedCustodyItems();
        List<HospitalOrderCount> hospitalOrderCounts = opsPatrolMapper.countOrdersByHospital().stream()
                .map(this::toHospitalCount)
                .toList();

        return new DashboardSummaryResponse(
                escortCounts,
                totalEscorts,
                orderCounts,
                totalOrders,
                openAlertsCount,
                unreturnedCustodyCount,
                hospitalOrderCounts
        );
    }

    private boolean createAlertIfAbsent(
            Long orderId,
            AlertType alertType,
            String alertKey,
            String severity,
            String message,
            LocalDateTime now
    ) {
        Long existingCount = orderAlertMapper.selectCount(
                new LambdaQueryWrapper<OrderAlertEntity>()
                        .eq(OrderAlertEntity::getAlertKey, alertKey)
        );
        if (existingCount != null && existingCount > 0) {
            return false;
        }

        OrderAlertEntity entity = new OrderAlertEntity();
        entity.setOrderId(orderId);
        entity.setAlertType(alertType);
        entity.setAlertKey(alertKey);
        entity.setSeverity(severity);
        entity.setMessage(truncate(message, 500));
        entity.setStatus(AlertStatus.OPEN);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);

        try {
            orderAlertMapper.insert(entity);
            return true;
        } catch (DuplicateKeyException ex) {
            return false;
        }
    }

    private AlertStatus resolveHandleTargetStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            return AlertStatus.HANDLED;
        }
        String normalized = rawStatus.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "HANDLED", "ACKNOWLEDGED", "RESOLVED" -> AlertStatus.HANDLED;
            case "DISMISSED" -> AlertStatus.DISMISSED;
            default -> throw new BizException(ErrorCode.BAD_REQUEST, "仅支持将告警状态更新为 HANDLED 或 DISMISSED");
        };
    }

    private HospitalOrderCount toHospitalCount(HospitalOrderCountRow row) {
        return new HospitalOrderCount(
                row.getHospitalName(),
                row.getOrderCount() == null ? 0L : row.getOrderCount()
        );
    }

    private OrderAlertResponse toResponse(OrderAlertEntity entity) {
        return new OrderAlertResponse(
                entity.getId(),
                entity.getOrderId(),
                entity.getAlertType(),
                entity.getAlertKey(),
                entity.getSeverity(),
                entity.getMessage(),
                entity.getStatus(),
                entity.getHandledBy(),
                entity.getHandledNote(),
                entity.getHandledAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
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
