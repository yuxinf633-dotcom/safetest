package com.netclass.library.kdc;

import com.netclass.library.kdc.config.KdcSettings;
import com.netclass.library.kdc.net.KdcTcpServer;

import java.io.IOException;

/**
 * KDC 入口：启动 TCP 监听（协议骨架）。刘紫妍在此之上接入数据库、真实票据与加密逻辑。
 */
public final class KdcApplication {

    // 加载配置、启动 TCP 监听并注册优雅关闭钩子
    public static void main(String[] args) throws IOException {
        KdcSettings settings = KdcSettings.load();
        KdcTcpServer server = new KdcTcpServer(settings);
        Runtime.getRuntime().addShutdownHook(new Thread(server::shutdownWorkers, "kdc-shutdown"));

        Thread listener = new Thread(server, "kdc-listener");
        listener.setDaemon(false);
        listener.start();
        System.out.println("KDC server started on " + settings.bindHost() + ":" + settings.bindPort()
                + " role=" + settings.role());
    }

    // 禁止实例化，仅通过 main 入口启动
    private KdcApplication() {
    }
}
