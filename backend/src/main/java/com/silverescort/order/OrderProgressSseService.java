package com.silverescort.order;

import com.silverescort.order.dto.OrderProgressEvent;
import com.silverescort.spi.OrderProgressEventPublisher;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class OrderProgressSseService implements OrderProgressEventPublisher {

    public static final String EVENT_ORDER_SNAPSHOT = "ORDER_SNAPSHOT";
    public static final String EVENT_ORDER_GRABBED = "ORDER_GRABBED";
    public static final String EVENT_MILESTONE_RECORDED = "MILESTONE_RECORDED";
    public static final String EVENT_ORDER_STATUS_CHANGED = "ORDER_STATUS_CHANGED";
    public static final String EVENT_ORDER_RATED = "ORDER_RATED";

    private static final Logger log = LoggerFactory.getLogger(OrderProgressSseService.class);
    private static final long DEFAULT_TIMEOUT_MS = 30L * 60L * 1000L;
    private static final int LOCK_STRIPE_COUNT = 256;

    private final ConcurrentMap<Long, CopyOnWriteArrayList<SseEmitter>> subscribers = new ConcurrentHashMap<>();
    private final Object[] orderLocks = new Object[LOCK_STRIPE_COUNT];

    public OrderProgressSseService() {
        for (int i = 0; i < LOCK_STRIPE_COUNT; i++) {
            orderLocks[i] = new Object();
        }
    }

    public SseEmitter subscribe(Long orderId, Object initialSnapshot) {
        return subscribe(orderId, initialSnapshot, DEFAULT_TIMEOUT_MS);
    }

    public SseEmitter subscribe(Long orderId, Object initialSnapshot, long timeoutMs) {
        SseEmitter emitter = new SseEmitter(timeoutMs);
        emitter.onCompletion(() -> removeEmitter(orderId, emitter));
        emitter.onTimeout(() -> {
            removeEmitter(orderId, emitter);
            safeComplete(emitter);
        });
        emitter.onError(ex -> removeEmitter(orderId, emitter));

        synchronized (lockFor(orderId)) {
            OrderProgressEvent snapshotEvent = new OrderProgressEvent(
                    orderId,
                    EVENT_ORDER_SNAPSHOT,
                    initialSnapshot,
                    LocalDateTime.now()
            );
            try {
                emitter.send(SseEmitter.event()
                        .name(EVENT_ORDER_SNAPSHOT)
                        .data(snapshotEvent, MediaType.APPLICATION_JSON));
            } catch (Exception ex) {
                safeCompleteWithError(emitter, ex);
                return emitter;
            }
            subscribers.compute(orderId, (key, existing) -> {
                CopyOnWriteArrayList<SseEmitter> list = existing != null ? existing : new CopyOnWriteArrayList<>();
                list.add(emitter);
                return list;
            });
        }
        return emitter;
    }

    @Override
    public void publish(Long orderId, String eventType, Object payload) {
        if (orderId == null || eventType == null || eventType.isBlank()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    broadcastNow(orderId, eventType, payload);
                }
            });
            return;
        }
        broadcastNow(orderId, eventType, payload);
    }

    private void broadcastNow(Long orderId, String eventType, Object payload) {
        try {
            synchronized (lockFor(orderId)) {
                CopyOnWriteArrayList<SseEmitter> orderEmitters = subscribers.get(orderId);
                if (orderEmitters == null || orderEmitters.isEmpty()) {
                    return;
                }
                OrderProgressEvent event = new OrderProgressEvent(
                        orderId,
                        eventType,
                        payload,
                        LocalDateTime.now()
                );
                for (SseEmitter emitter : orderEmitters) {
                    try {
                        emitter.send(SseEmitter.event()
                                .name(eventType)
                                .data(event, MediaType.APPLICATION_JSON));
                    } catch (Exception ex) {
                        log.debug("Removing dead SSE emitter for orderId={}", orderId, ex);
                        removeEmitterLocked(orderId, emitter);
                        safeCompleteWithError(emitter, ex);
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to broadcast SSE event type={} for orderId={}", eventType, orderId, ex);
        }
    }

    public int activeSubscriberCount(Long orderId) {
        if (orderId == null) {
            return 0;
        }
        synchronized (lockFor(orderId)) {
            CopyOnWriteArrayList<SseEmitter> list = subscribers.get(orderId);
            return list == null ? 0 : list.size();
        }
    }

    public void completeEmitters(Long orderId) {
        if (orderId == null) {
            return;
        }
        synchronized (lockFor(orderId)) {
            CopyOnWriteArrayList<SseEmitter> removed = subscribers.remove(orderId);
            if (removed == null) {
                return;
            }
            for (SseEmitter emitter : removed) {
                safeComplete(emitter);
            }
        }
    }

    @PreDestroy
    public void shutdown() {
        List<Long> orderIds = List.copyOf(subscribers.keySet());
        for (Long orderId : orderIds) {
            completeEmitters(orderId);
        }
    }

    private void removeEmitter(Long orderId, SseEmitter emitter) {
        if (orderId == null) {
            return;
        }
        synchronized (lockFor(orderId)) {
            removeEmitterLocked(orderId, emitter);
        }
    }

    private void removeEmitterLocked(Long orderId, SseEmitter emitter) {
        subscribers.computeIfPresent(orderId, (key, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }

    private Object lockFor(Long orderId) {
        return orderLocks[Math.floorMod(Objects.hashCode(orderId), LOCK_STRIPE_COUNT)];
    }

    private void safeComplete(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (RuntimeException ignored) {
        }
    }

    private void safeCompleteWithError(SseEmitter emitter, Throwable ex) {
        try {
            emitter.completeWithError(ex);
        } catch (RuntimeException ignored) {
        }
    }
}
