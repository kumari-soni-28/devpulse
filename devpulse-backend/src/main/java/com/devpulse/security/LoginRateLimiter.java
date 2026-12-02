package com.devpulse.security;

import com.devpulse.config.AppProperties;
import com.devpulse.exception.TooManyRequestsException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window rate limiter protecting login endpoints from brute-force attempts.
 */
@Component
public class LoginRateLimiter {

    private final int maxAttempts;
    private final long windowSeconds;
    private final Map<String, Deque<Instant>> attemptsByKey = new ConcurrentHashMap<>();

    public LoginRateLimiter(AppProperties appProperties) {
        this.maxAttempts = Math.max(1, appProperties.getSecurity().getLoginRateLimit().getMaxAttempts());
        this.windowSeconds = Math.max(10, appProperties.getSecurity().getLoginRateLimit().getWindowSeconds());
    }

    public void checkAllowed(String key) {
        Instant cutoff = Instant.now().minusSeconds(windowSeconds);
        Deque<Instant> timestamps = attemptsByKey.get(key);
        if (timestamps == null) {
            return;
        }
        synchronized (timestamps) {
            pruneOld(timestamps, cutoff);
            if (timestamps.size() >= maxAttempts) {
                throw new TooManyRequestsException("Too many failed login attempts. Please try again later.");
            }
        }
    }

    public void recordFailure(String key) {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(windowSeconds);
        if (attemptsByKey.size() > 512) {
            pruneStaleEntries(cutoff);
        }
        Deque<Instant> timestamps = attemptsByKey.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            pruneOld(timestamps, cutoff);
            timestamps.addLast(now);
        }
    }

    public void recordSuccess(String key) {
        attemptsByKey.remove(key);
    }

    private void pruneStaleEntries(Instant cutoff) {
        attemptsByKey.entrySet().removeIf(entry -> {
            Deque<Instant> timestamps = entry.getValue();
            synchronized (timestamps) {
                pruneOld(timestamps, cutoff);
                return timestamps.isEmpty();
            }
        });
    }

    private void pruneOld(Deque<Instant> timestamps, Instant cutoff) {
        while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
            timestamps.pollFirst();
        }
    }
}
