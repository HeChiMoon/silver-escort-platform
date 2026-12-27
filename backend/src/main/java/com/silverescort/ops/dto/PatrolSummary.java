package com.silverescort.ops.dto;

import java.time.LocalDateTime;

public record PatrolSummary(
        int lateArrivalCreated,
        int milestoneStagnantCreated,
        int unreturnedCustodyCreated,
        int totalCreated,
        int lateArrivalScanned,
        int milestoneStagnantScanned,
        int unreturnedCustodyScanned,
        LocalDateTime executedAt
) {
}
