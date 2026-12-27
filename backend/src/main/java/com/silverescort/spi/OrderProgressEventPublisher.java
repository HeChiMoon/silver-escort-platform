package com.silverescort.spi;

public interface OrderProgressEventPublisher {

    void publish(Long orderId, String eventType, Object payload);
}
