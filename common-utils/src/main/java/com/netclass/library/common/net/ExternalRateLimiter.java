package com.netclass.library.common.net;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window rate limit for external-network requests (design doc ERR_FREQ_LIMIT).
 */
public final class ExternalRateLimiter {

    private final int maxRequests;
    private final long windowMs;
    private final ConcurrentHashMap<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    public ExternalRateLimiter(int maxRequests, long windowMs) {
        this.maxRequests = Math.max(1, maxRequests);
        this.windowMs = Math.max(1000L, windowMs);
    }

    /**
     * @return true if allowed; false if rate exceeded
     */
    public boolean tryAcquire(String clientKey) {
        if (clientKey == null || clientKey.isBlank()) {
            clientKey = "_anonymous";
        }
        long now = System.currentTimeMillis();
        Deque<Long> q = buckets.computeIfAbsent(clientKey, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > windowMs) {
                q.pollFirst();
            }
            if (q.size() >= maxRequests) {
                return false;
            }
            q.addLast(now);
            return true;
        }
    }
}
