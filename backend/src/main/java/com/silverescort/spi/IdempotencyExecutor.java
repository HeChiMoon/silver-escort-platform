package com.silverescort.spi;

import java.util.function.Supplier;

public interface IdempotencyExecutor {

    <T> T execute(
            Long userId,
            String requestPath,
            String idempotencyKey,
            Object requestPayload,
            Class<T> responseType,
            Supplier<T> action
    );
}
