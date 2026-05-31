/**
 * ExternalRateLimiter - 外网请求滑动窗口限流（ERR_FREQ_LIMIT）
 *
 * 帧头 flags bit0=1 时，Server/KDC 对同一 clientId 限制单位时间请求次数。
 */
package com.netclass.library.common.net;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

public final class ExternalRateLimiter {

    private final int maxRequests;
    private final long windowMs;
    private final ConcurrentHashMap<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    public ExternalRateLimiter(int maxRequests, long windowMs) {
        this.maxRequests = Math.max(1, maxRequests);
        this.windowMs = Math.max(1000L, windowMs);
    }

    /** @return true 允许；false 触发 ERR_FREQ_LIMIT */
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
