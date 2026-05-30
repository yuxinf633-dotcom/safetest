package com.netclass.library.server;

import java.io.IOException;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.net.LibraryTcpServer;

/**
 * Library Server 启动入口。
 *
 * <p>运行 server 模块时，main 方法会加载配置、创建 TCP 服务端，并启动监听线程。</p>
 */
public final class LibraryServerApplication {

    /** 程序入口：加载配置，启动图书馆服务端监听器。 */
    public static void main(String[] args) throws IOException {
        LibrarySettings settings = LibrarySettings.load();
        LibraryTcpServer server = new LibraryTcpServer(settings);
        // JVM 退出时关闭工作线程，避免服务端残留后台线程。
        Runtime.getRuntime().addShutdownHook(new Thread(server::shutdownWorkers, "library-shutdown"));

        Thread listener = new Thread(server, "library-listener");
        listener.setDaemon(false);
        listener.start();
    }

    /** 工具入口类不允许被实例化。 */
    private LibraryServerApplication() {
    }
}
