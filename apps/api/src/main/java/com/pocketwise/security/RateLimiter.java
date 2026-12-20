package com.pocketwise.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * In-process fixed-window rate limiter. Adequate for a single API instance; replace with a shared
 * store (e.g. Redis) before running multiple instances. Keys must not contain raw PII.
 */
@Component
public class RateLimiter {

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public RateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** Records one hit; returns false when the key exceeded {@code limit} within {@code window}. */
    public boolean tryAcquire(String key, int limit, Duration window) {
        Instant now = clock.instant();
        Window w = windows.compute(key, (k, existing) -> {
            if (existing == null || now.isAfter(existing.resetsAt)) {
                return new Window(now.plus(window), 1);
            }
            return new Window(existing.resetsAt, existing.count + 1);
        });
        return w.count <= limit;
    }

    /** Checks without recording a hit. */
    public boolean isBlocked(String key, int limit) {
        Window w = windows.get(key);
        return w != null && clock.instant().isBefore(w.resetsAt) && w.count >= limit;
    }

    public void reset(String key) {
        windows.remove(key);
    }

    @Scheduled(fixedDelay = 300_000)
    void evictExpired() {
        Instant now = clock.instant();
        windows.entrySet().removeIf(e -> now.isAfter(e.getValue().resetsAt));
    }

    private record Window(Instant resetsAt, int count) {}
}
