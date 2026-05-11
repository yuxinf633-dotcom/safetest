package com.netclass.library.kdc.net;

import com.netclass.library.kdc.config.KdcSettings;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal TCP accept loop. Each connection: one framed request → one framed response (matches client {@code TcpExchange}).
 */
public final class KdcTcpServer implements Runnable {

    private final KdcSettings settings;
    private final ExecutorService workers = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "kdc-worker");
        t.setDaemon(true);
        return t;
    });

    public KdcTcpServer(KdcSettings settings) {
        this.settings = settings;
    }

    @Override
    public void run() {
        try (ServerSocket ss = new ServerSocket()) {
            ss.bind(new InetSocketAddress(settings.bindHost(), settings.bindPort()));
            System.out.println("KDC listening on " + settings.bindHost() + ":" + settings.bindPort());
            while (!Thread.interrupted()) {
                Socket socket = ss.accept();
                workers.submit(new KdcClientSession(socket, settings));
            }
        } catch (IOException e) {
            System.err.println("KDC server stopped: " + e.getMessage());
        } finally {
            workers.shutdown();
        }
    }

    public void shutdownWorkers() {
        workers.shutdownNow();
    }
}
