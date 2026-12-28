package com.silverescort.security;

import com.silverescort.common.*;
import com.silverescort.common.config.AppProperties;
import java.time.Duration;
import org.springframework.stereotype.Service;

@Service
public class RateLimitService {
    private final EphemeralStore store;
    private final AppProperties.RateLimit limits;
    public RateLimitService(EphemeralStore store, AppProperties properties) {
        this.store = store;
        limits = properties.getRateLimit();
    }
    public void check(String scope, String identity) {
        if (store.isLocked("rl:" + scope + ":lock:" + identity)) throw new BizException(error(scope));
    }
    private ErrorCode error(String scope) {
        return "custody".equals(scope) ? ErrorCode.CUSTODY_CODE_LOCKED : ErrorCode.TOO_MANY_REQUESTS;
    }
    public void failed(String scope, String identity) {
        boolean login = "login".equals(scope);
        int window = login ? limits.getLoginWindowSeconds() : limits.getCustodyCodeWindowSeconds();
        int threshold = login ? limits.getLoginMaxFailures() : limits.getCustodyCodeMaxFailures();
        if (store.incrementWithTtl("rl:" + scope + ":fail:" + identity, Duration.ofSeconds(window)) >= threshold) {
            store.setLock("rl:" + scope + ":lock:" + identity, Duration.ofSeconds(login ? limits.getLoginLockSeconds() : limits.getCustodyCodeLockSeconds()));
            throw new BizException(error(scope));
        }
    }
    public void success(String scope, String identity) { store.delete("rl:" + scope + ":fail:" + identity); }
    public void order(Long userId) {
        if (store.incrementWithTtl("rl:order:create:" + userId, Duration.ofMinutes(1)) > limits.getOrderCreateMaxPerMinute())
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS);
    }
}
