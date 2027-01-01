package io.oncalllens.connector.api;

/**
 * Simple token-bucket limiter for connector HTTP calls.
 * {@code permitsPerSecond <= 0} disables limiting.
 */
public final class RateLimiter {
    private final double permitsPerSecond;
    private final double burst;
    private double tokens;
    private long lastNanos;

    public RateLimiter(double permitsPerSecond, int burst) {
        this.permitsPerSecond = permitsPerSecond;
        this.burst = Math.max(1, burst);
        this.tokens = this.burst;
        this.lastNanos = System.nanoTime();
    }

    public static RateLimiter unlimited() {
        return new RateLimiter(0, 1);
    }

    public synchronized void acquire() {
        if (permitsPerSecond <= 0) {
            return;
        }
        refill();
        while (tokens < 1.0) {
            double missing = 1.0 - tokens;
            long sleepMs = Math.max(1L, (long) Math.ceil(missing / permitsPerSecond * 1000.0));
            try {
                wait(sleepMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted while waiting for rate limit", e);
            }
            refill();
        }
        tokens -= 1.0;
    }

    public synchronized boolean tryAcquire() {
        if (permitsPerSecond <= 0) {
            return true;
        }
        refill();
        if (tokens >= 1.0) {
            tokens -= 1.0;
            return true;
        }
        return false;
    }

    private void refill() {
        long now = System.nanoTime();
        double elapsed = (now - lastNanos) / 1_000_000_000.0;
        lastNanos = now;
        tokens = Math.min(burst, tokens + elapsed * permitsPerSecond);
    }
}
