package com.silverescort.security;

import java.time.Duration;

public interface EphemeralStore {
    void set(String key, String value, Duration ttl);
    String get(String key);
    String getAndDelete(String key);
    void delete(String key);
    long incrementWithTtl(String key, Duration ttl);
    default boolean isLocked(String key) { return get(key) != null; }
    default void setLock(String key, Duration ttl) { set(key, "1", ttl); }
}
