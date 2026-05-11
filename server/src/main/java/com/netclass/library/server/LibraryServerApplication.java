package com.netclass.library.server;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.net.LibraryTcpServer;

import java.io.IOException;

/**
 * 图书馆服务入口。当前为协议占位；冯宇欣在此接入 ST 校验、权限与数据库。
 */
public final class LibraryServerApplication {

    public static void main(String[] args) throws IOException {
        LibrarySettings settings = LibrarySettings.load();
        LibraryTcpServer server = new LibraryTcpServer(settings);
        Runtime.getRuntime().addShutdownHook(new Thread(server::shutdownWorkers, "library-shutdown"));

        Thread listener = new Thread(server, "library-listener");
        listener.setDaemon(false);
        listener.start();
    }

    private LibraryServerApplication() {
    }
}
