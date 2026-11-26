package com.uday.jobs.ratelimit;

public class RateLimitedException extends RuntimeException {
    private final long retryAfterMillis;

    public RateLimitedException(long retryAfterMillis) {
        super("Rate limit exceeded");
        this.retryAfterMillis = retryAfterMillis;
    }

    public long getRetryAfterMillis() { return retryAfterMillis; }
}
