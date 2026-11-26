package com.uday.jobs.ratelimit;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Sliding-window-log rate limiter: remembers the timestamp of every accepted request per key and
 * allows a new one only if fewer than maxRequests fall inside the last windowMillis.
 * In-memory, so it limits a single instance; a multi-instance deployment would back this with Redis.
 */
public class SlidingWindowRateLimiter {
    private final int maxRequests;
    private final long windowMillis;
    private final LongSupplier clock;
    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    public SlidingWindowRateLimiter(int maxRequests, long windowMillis) {
        this(maxRequests, windowMillis, System::currentTimeMillis);
    }

    public SlidingWindowRateLimiter(int maxRequests, long windowMillis, LongSupplier clock) {
        this.maxRequests = maxRequests;
        this.windowMillis = windowMillis;
        this.clock = clock;
    }

    public boolean tryAcquire(String key) {
        long now = clock.getAsLong();
        Deque<Long> window = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (window) {
            evictExpired(window, now);
            if (window.size() >= maxRequests) {
                return false;
            }
            window.addLast(now);
            return true;
        }
    }

    /** How long until the next request for this key would be accepted (0 if one would be accepted now). */
    public long retryAfterMillis(String key) {
        long now = clock.getAsLong();
        Deque<Long> window = hits.get(key);
        if (window == null) {
            return 0;
        }
        synchronized (window) {
            evictExpired(window, now);
            if (window.size() < maxRequests) {
                return 0;
            }
            return Math.max(1, window.peekFirst() + windowMillis - now);
        }
    }

    private void evictExpired(Deque<Long> window, long now) {
        while (!window.isEmpty() && now - window.peekFirst() >= windowMillis) {
            window.pollFirst();
        }
    }
}
