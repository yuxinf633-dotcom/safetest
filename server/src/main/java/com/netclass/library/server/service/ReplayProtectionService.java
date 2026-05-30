package com.netclass.library.server.service;

import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.dto.AuthenticatorDto;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 防重放攻击服务。
 *
 * <p>客户端每次 AP 请求都会带 Authenticator，里面有 clientId、timestamp 和 sequence。
 * 服务端记录每个客户端已经见过的最大 sequence，如果旧序号再次出现，就认为这是重放包。</p>
 */
public final class ReplayProtectionService {

    private static final ReplayProtectionService GLOBAL = new ReplayProtectionService();
    private static final AtomicBoolean DAEMON_STARTED = new AtomicBoolean(false);

    private final ConcurrentHashMap<String, Integer> maxSeqByClient = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> lastSeenMillis = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> stIssuedAtByClient = new ConcurrentHashMap<>();

    /**
     * 全局共享防重放实例。
     *
     * <p>所有客户端连接共用它，才能发现“同一个用户在不同连接里重复提交旧包”的情况。</p>
     */
    public static ReplayProtectionService global() {
        if (DAEMON_STARTED.compareAndSet(false, true)) {
            GLOBAL.startCleanupDaemon(30L * 60_000L, 10L * 60_000L);
        }
        return GLOBAL;
    }

    /**
     * 校验 Authenticator 是否被重放。
     *
     * <p>如果用户拿到新的 ST，issuedAt 会变化，此时 sequence 窗口重置；
     * 如果还是同一张 ST，则 sequence 必须严格递增。</p>
     */
    public synchronized void verify(AuthenticatorDto authenticator, long stIssuedAtMillis) throws ApSecurityException {
        String clientId = authenticator.clientId();
        Long knownSt = stIssuedAtByClient.get(clientId);
        if (knownSt == null || knownSt != stIssuedAtMillis) {
            maxSeqByClient.remove(clientId);
            stIssuedAtByClient.put(clientId, stIssuedAtMillis);
        }
        Integer previous = maxSeqByClient.get(clientId);
        if (previous != null && authenticator.sequence() <= previous) {
            throw new ApSecurityException(StatusCodes.ERR_REPLAY_DETECTED, "Authenticator sequence replay detected");
        }
        maxSeqByClient.merge(clientId, authenticator.sequence(), Math::max);
        lastSeenMillis.put(clientId, System.currentTimeMillis());
    }

    /** 定时清理长期没有访问的客户端记录，避免内存表一直增长。 */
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
                    stIssuedAtByClient.remove(clientId);
                }
            });
        }, periodMs, periodMs, TimeUnit.MILLISECONDS);
    }
}
