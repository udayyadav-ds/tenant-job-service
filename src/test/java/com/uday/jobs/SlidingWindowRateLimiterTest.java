package com.uday.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.uday.jobs.ratelimit.SlidingWindowRateLimiter;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class SlidingWindowRateLimiterTest {

    @Test
    void allowsUpToLimitThenBlocksUntilWindowSlides() {
        AtomicLong clock = new AtomicLong(0);
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(3, 1000, clock::get);

        assertTrue(limiter.tryAcquire("a"));
        clock.set(100);
        assertTrue(limiter.tryAcquire("a"));
        clock.set(200);
        assertTrue(limiter.tryAcquire("a"));
        clock.set(300);
        assertFalse(limiter.tryAcquire("a"));
        assertEquals(700, limiter.retryAfterMillis("a"));   // oldest hit (t=0) leaves the window at t=1000

        clock.set(1000);                                     // t=0 hit expires, a slot opens
        assertTrue(limiter.tryAcquire("a"));
        assertFalse(limiter.tryAcquire("a"));
    }

    @Test
    void keysAreIndependent() {
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(1, 1000, () -> 0L);
        assertTrue(limiter.tryAcquire("tenant-a"));
        assertFalse(limiter.tryAcquire("tenant-a"));
        assertTrue(limiter.tryAcquire("tenant-b"));
    }
}
