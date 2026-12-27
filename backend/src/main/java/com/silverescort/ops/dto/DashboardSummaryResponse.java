package com.silverescort.ops.dto;

import java.util.List;
import java.util.Map;

public record DashboardSummaryResponse(
        Map<String, Long> escortCountsByAuditStatus,
        long totalEscorts,
        Map<String, Long> orderCountsByStatus,
        long totalOrders,
        long openAlertsCount,
        long unreturnedCustodyCount,
        List<HospitalOrderCount> hospitalOrderCounts
) {
}
