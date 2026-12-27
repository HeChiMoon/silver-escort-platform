package com.silverescort.ops;

import com.silverescort.common.config.AppProperties;
import com.silverescort.ops.dto.PatrolSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OrderPatrolScheduler {

    private static final Logger log = LoggerFactory.getLogger(OrderPatrolScheduler.class);

    private final AppProperties appProperties;
    private final OrderAlertService orderAlertService;

    public OrderPatrolScheduler(AppProperties appProperties, OrderAlertService orderAlertService) {
        this.appProperties = appProperties;
        this.orderAlertService = orderAlertService;
    }

    @Scheduled(fixedDelayString = "${app.patrol.fixed-delay-ms:60000}")
    public void scheduledPatrol() {
        if (!appProperties.getPatrol().isEnabled()) {
            return;
        }
        try {
            PatrolSummary summary = orderAlertService.runPatrolNow();
            if (summary.totalCreated() > 0) {
                log.info(
                        "Order patrol created {} alerts (late={}, stagnant={}, custody={})",
                        summary.totalCreated(),
                        summary.lateArrivalCreated(),
                        summary.milestoneStagnantCreated(),
                        summary.unreturnedCustodyCreated()
                );
            }
        } catch (Exception ex) {
            log.error("Scheduled order patrol failed", ex);
        }
    }
}
