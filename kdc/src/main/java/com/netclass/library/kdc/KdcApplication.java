package com.netclass.library.kdc;

import com.netclass.library.kdc.config.KdcSettings;
import com.netclass.library.kdc.net.KdcTcpServer;

import java.io.IOException;

/**
 * KDC 入口：启动 TCP 监听（协议骨架）。刘紫妍在此之上接入数据库、真实票据与加密逻辑。
 */
public final class KdcApplication {

    public static void main(String[] args) throws IOException {
        KdcSettings settings = KdcSettings.load();
        KdcTcpServer server = new KdcTcpServer(settings);
        Runtime.getRuntime().addShutdownHook(new Thread(server::shutdownWorkers, "kdc-shutdown"));

        Thread listener = new Thread(server, "kdc-listener");
        listener.setDaemon(false);
        listener.start();
    }

    private KdcApplication() {
    }
}
