package com.netclass.library.common.net;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Simulates unreliable network (design doc ~10% packet loss).
 */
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

    /**
     * Call before send. @return true if this packet should be dropped (not sent).
     */
    public boolean shouldDropOutbound() {
        return dropProbability > 0 && ThreadLocalRandom.current().nextDouble() < dropProbability;
    }

    /**
     * Call after receive (or before processing). @return true if received packet should be discarded.
     */
    public boolean shouldDropInbound() {
        return shouldDropOutbound();
    }

    public void maybeDelay() throws InterruptedException {
        if (extraDelayMs > 0) {
            Thread.sleep(extraDelayMs);
        }
    }
}
