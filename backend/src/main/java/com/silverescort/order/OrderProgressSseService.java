package com.silverescort.order;

import com.silverescort.order.dto.OrderProgressEvent;
import com.silverescort.spi.OrderProgressEventPublisher;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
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

    private final ConcurrentMap<Long, CopyOnWriteArrayList<SseEmitter>> subscribers = new ConcurrentHashMap<>();

    public SseEmitter subscribe(Long orderId, Object initialSnapshot) {
        return subscribe(orderId, initialSnapshot, DEFAULT_TIMEOUT_MS);
    }

    public SseEmitter subscribe(Long orderId, Object initialSnapshot, long timeoutMs) {
        SseEmitter emitter = new SseEmitter(timeoutMs);
        CopyOnWriteArrayList<SseEmitter> orderEmitters = subscribers.computeIfAbsent(
                orderId,
                key -> new CopyOnWriteArrayList<>()
        );
        orderEmitters.add(emitter);

        emitter.onCompletion(() -> removeEmitter(orderId, emitter));
        emitter.onTimeout(() -> {
            removeEmitter(orderId, emitter);
            safeComplete(emitter);
        });
        emitter.onError(ex -> removeEmitter(orderId, emitter));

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
        } catch (IOException | IllegalStateException ex) {
            removeEmitter(orderId, emitter);
            safeCompleteWithError(emitter, ex);
        }
        return emitter;
    }

    @Override
    public void publish(Long orderId, String eventType, Object payload) {
        if (orderId == null || eventType == null || eventType.isBlank()) {
            return;
        }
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
            } catch (IOException | IllegalStateException ex) {
                log.debug("Removing dead SSE emitter for orderId={}", orderId, ex);
                removeEmitter(orderId, emitter);
                safeCompleteWithError(emitter, ex);
            }
        }
    }

    public int activeSubscriberCount(Long orderId) {
        CopyOnWriteArrayList<SseEmitter> list = subscribers.get(orderId);
        return list == null ? 0 : list.size();
    }

    public void completeEmitters(Long orderId) {
        CopyOnWriteArrayList<SseEmitter> removed = subscribers.remove(orderId);
        if (removed == null) {
            return;
        }
        for (SseEmitter emitter : removed) {
            safeComplete(emitter);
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
        subscribers.computeIfPresent(orderId, (key, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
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
