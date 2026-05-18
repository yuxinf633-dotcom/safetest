package com.netclass.library.server.service;

import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.dto.AuthenticatorDto;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 防重放：按 clientId 记录最大 sequence；后台定期清理过期条目。
 */
public final class ReplayProtectionService {

    private static final ReplayProtectionService GLOBAL = new ReplayProtectionService();
    private static final AtomicBoolean DAEMON_STARTED = new AtomicBoolean(false);

    private final ConcurrentHashMap<String, Integer> maxSeqByClient = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> lastSeenMillis = new ConcurrentHashMap<>();

    public static ReplayProtectionService global() {
        if (DAEMON_STARTED.compareAndSet(false, true)) {
            GLOBAL.startCleanupDaemon(30L * 60_000L, 10L * 60_000L);
        }
        return GLOBAL;
    }

    public synchronized void verify(AuthenticatorDto authenticator) throws ApSecurityException {
        String clientId = authenticator.clientId();
        Integer previous = maxSeqByClient.get(clientId);
        if (previous != null && authenticator.sequence() <= previous) {
            throw new ApSecurityException(StatusCodes.ERR_REPLAY_DETECTED, "Authenticator sequence replay detected");
        }
        maxSeqByClient.merge(clientId, authenticator.sequence(), Math::max);
        lastSeenMillis.put(clientId, System.currentTimeMillis());
    }

    public void startCleanupDaemon(long entryTtlMs, long periodMs) {
        ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "replay-cleanup");
            t.setDaemon(true);
            return t;
        });
        exec.scheduleAtFixedRate(() -> {
            long now = System.currentTimeMillis();
            lastSeenMillis.forEach((clientId, seenAt) -> {
                if (now - seenAt > entryTtlMs) {
                    lastSeenMillis.remove(clientId);
                    maxSeqByClient.remove(clientId);
                }
            });
        }, periodMs, periodMs, TimeUnit.MILLISECONDS);
    }
}
