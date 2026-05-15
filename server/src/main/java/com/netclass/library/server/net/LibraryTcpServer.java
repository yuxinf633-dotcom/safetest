package com.netclass.library.server.net;

import com.netclass.library.server.config.LibrarySettings;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
                Socket socket = ss.accept();
                workers.submit(new LibraryClientSession(socket, settings));
            }
        } catch (IOException e) {
            System.err.println("Library server stopped: " + e.getMessage());
        } finally {
            workers.shutdown();
        }
    }

    public void shutdownWorkers() {
        workers.shutdownNow();
    }
}
