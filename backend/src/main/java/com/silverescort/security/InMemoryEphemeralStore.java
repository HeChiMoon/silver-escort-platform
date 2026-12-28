package com.silverescort.security;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class InMemoryEphemeralStore implements EphemeralStore {
    private record Entry(String value, long deadline) {
        boolean alive() { return deadline - System.nanoTime() > 0; }
    }
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    public void set(String key, String value, Duration ttl) {
        entries.put(key, new Entry(value, System.nanoTime() + ttl.toNanos()));
    }
    public String get(String key) {
        Entry entry = entries.computeIfPresent(key, (ignored, value) -> value.alive() ? value : null);
        return entry == null ? null : entry.value();
    }
    public String getAndDelete(String key) {
        Entry entry = entries.remove(key);
        return entry != null && entry.alive() ? entry.value() : null;
    }
    public void delete(String key) { entries.remove(key); }
    public long incrementWithTtl(String key, Duration ttl) {
        Entry entry = entries.compute(key, (ignored, old) -> old == null || !old.alive()
                ? new Entry("1", System.nanoTime() + ttl.toNanos())
                : new Entry(Long.toString(Long.parseLong(old.value()) + 1), old.deadline()));
        return Long.parseLong(entry.value());
    }
    @Scheduled(fixedDelay = 60000)
    public void purgeExpired() { entries.entrySet().removeIf(item -> !item.getValue().alive()); }
}
