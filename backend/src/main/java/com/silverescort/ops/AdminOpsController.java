package com.silverescort.ops;

import com.silverescort.auth.SecurityUtils;
import com.silverescort.common.ApiResponse;
import com.silverescort.common.PageResponse;
import com.silverescort.domain.enums.AlertStatus;
import com.silverescort.domain.enums.AlertType;
import com.silverescort.ops.dto.AuditLogResponse;
import com.silverescort.ops.dto.DashboardSummaryResponse;
import com.silverescort.ops.dto.HandleAlertRequest;
import com.silverescort.ops.dto.OrderAlertResponse;
import com.silverescort.ops.dto.PatrolSummary;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminOpsController {

    private final AuditLogService auditLogService;
    private final OrderAlertService orderAlertService;

    public AdminOpsController(AuditLogService auditLogService, OrderAlertService orderAlertService) {
        this.auditLogService = auditLogService;
        this.orderAlertService = orderAlertService;
    }

    @GetMapping("/audit-logs")
    public ApiResponse<PageResponse<AuditLogResponse>> queryAuditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) Long actorUserId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ApiResponse.ok(auditLogService.queryLogs(
                SecurityUtils.currentUser(),
                action,
                resourceType,
                actorUserId,
                page,
                size
        ));
    }

    @GetMapping("/alerts")
    public ApiResponse<PageResponse<OrderAlertResponse>> listAlerts(
            @RequestParam(required = false) AlertStatus status,
            @RequestParam(required = false) AlertType alertType,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ApiResponse.ok(orderAlertService.listAlerts(
                SecurityUtils.currentUser(),
                status,
                alertType,
                page,
                size
        ));
    }

    @PostMapping("/alerts/{alertId}/handle")
    public ApiResponse<OrderAlertResponse> handleAlert(
            @PathVariable Long alertId,
            @Valid @RequestBody(required = false) HandleAlertRequest request
    ) {
        return ApiResponse.ok(orderAlertService.handleAlert(SecurityUtils.currentUser(), alertId, request));
    }

    @PostMapping("/patrol/run")
    public ApiResponse<PatrolSummary> runPatrolNow() {
        return ApiResponse.ok(orderAlertService.runPatrolAsAdmin(SecurityUtils.currentUser()));
    }

    @GetMapping("/dashboard/summary")
    public ApiResponse<DashboardSummaryResponse> getDashboardSummary() {
        return ApiResponse.ok(orderAlertService.getDashboardSummary(SecurityUtils.currentUser()));
    }
}
