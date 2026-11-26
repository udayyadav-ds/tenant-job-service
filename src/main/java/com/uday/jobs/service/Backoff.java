package com.uday.jobs.service;

/** Exponential backoff: base, 2*base, 4*base ... capped. attempt is 1-based (the attempt that just failed). */
public final class Backoff {
    private final long baseMillis;
    private final long capMillis;

    public Backoff(long baseMillis, long capMillis) {
        this.baseMillis = baseMillis;
        this.capMillis = capMillis;
    }

    public long delayMillis(int attempt) {
        int exponent = Math.min(Math.max(attempt, 1) - 1, 30);
        return Math.min(baseMillis * (1L << exponent), capMillis);
    }
}
