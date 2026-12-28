package com.silverescort.security;

import com.silverescort.common.config.AppProperties;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
@Primary
@ConditionalOnProperty(name = "app.redis.enabled", havingValue = "true")
public class RedisEphemeralStore implements EphemeralStore {
    private static final DefaultRedisScript<Long> INCREMENT = new DefaultRedisScript<>(
            "local n=redis.call('INCR',KEYS[1]); if n==1 then redis.call('PEXPIRE',KEYS[1],ARGV[1]) end; return n", Long.class);
    private final StringRedisTemplate redis;
    private final InMemoryEphemeralStore memory;
    private final boolean fallback;
    public RedisEphemeralStore(StringRedisTemplate redis, InMemoryEphemeralStore memory, AppProperties properties) {
        this.redis = redis;
        this.memory = memory;
        this.fallback = properties.getRedis().getFallbackToMemory();
    }
    private <T> T run(Supplier<T> primary, Supplier<T> secondary) {
        try { return primary.get(); }
        catch (DataAccessException unavailable) {
            if (!fallback) throw unavailable;
            LoggerFactory.getLogger(getClass()).warn("Redis unavailable; using process-local ephemeral state");
            return secondary.get();
        }
    }
    public void set(String key, String value, Duration ttl) {
        run(() -> { redis.opsForValue().set(key, value, ttl); return true; },
                () -> { memory.set(key, value, ttl); return true; });
    }
    public String get(String key) { return run(() -> redis.opsForValue().get(key), () -> memory.get(key)); }
    public String getAndDelete(String key) { return run(() -> redis.opsForValue().getAndDelete(key), () -> memory.getAndDelete(key)); }
    public void delete(String key) { memory.delete(key); run(() -> redis.delete(key), () -> false); }
    public long incrementWithTtl(String key, Duration ttl) {
        return run(() -> redis.execute(INCREMENT, List.of(key), Long.toString(ttl.toMillis())), () -> memory.incrementWithTtl(key, ttl));
    }
}
