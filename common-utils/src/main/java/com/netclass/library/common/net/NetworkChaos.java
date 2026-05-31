/**
 * NetworkChaos - 联调用的网络故障模拟（丢包、额外延迟）
 *
 * 由 client/server/kdc 的 network.drop.probability、network.extra.delay.ms 配置。
 */
package com.netclass.library.common.net;

import java.util.concurrent.ThreadLocalRandom;

public final class NetworkChaos {

    private final double dropProbability;
    private final long extraDelayMs;

    public NetworkChaos(double dropProbability, long extraDelayMs) {
        this.dropProbability = Math.max(0.0, Math.min(1.0, dropProbability));
        this.extraDelayMs = Math.max(0L, extraDelayMs);
    }

    public static NetworkChaos disabled() {
        return new NetworkChaos(0.0, 0L);
    }

    /** 发送前调用：true 表示模拟丢包（不发/不处理） */
    public boolean shouldDropOutbound() {
        return dropProbability > 0 && ThreadLocalRandom.current().nextDouble() < dropProbability;
    }

    /** 接收后调用：true 表示模拟丢弃已收包 */
    public boolean shouldDropInbound() {
        return shouldDropOutbound();
    }

    public void maybeDelay() throws InterruptedException {
        if (extraDelayMs > 0) {
            Thread.sleep(extraDelayMs);
        }
    }
}
