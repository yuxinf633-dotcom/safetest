package com.netclass.library.server.net;

import com.netclass.library.server.config.LibrarySettings;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Library Server 的 TCP 监听器。
 *
 * <p>它只负责监听端口和接收连接；每来一个客户端连接，就交给 LibraryClientSession 去处理。</p>
 */
public final class LibraryTcpServer implements Runnable {

    private final LibrarySettings settings;
    private final ExecutorService workers = Executors.newFixedThreadPool(10, r -> {
        Thread t = new Thread(r, "library-worker");
        t.setDaemon(true);
        return t;
    });

    public LibraryTcpServer(LibrarySettings settings) {
        this.settings = settings;
    }

    @Override
    public void run() {
        try (ServerSocket ss = new ServerSocket()) {
            ss.bind(new InetSocketAddress(settings.bindHost(), settings.bindPort()));
            System.out.println("Library server listening on " + settings.bindHost() + ":" + settings.bindPort());
            while (!Thread.interrupted()) {
                // accept 阻塞等待客户端连接，收到连接后丢进线程池处理。
                Socket socket = ss.accept();
                workers.submit(new LibraryClientSession(socket, settings));
            }
        } catch (IOException e) {
            System.err.println("Library server stopped: " + e.getMessage());
        } finally {
            workers.shutdown();
        }
    }

    /** 关闭工作线程池，供应用退出时的 shutdown hook 调用。 */
    public void shutdownWorkers() {
        workers.shutdownNow();
    }
}
