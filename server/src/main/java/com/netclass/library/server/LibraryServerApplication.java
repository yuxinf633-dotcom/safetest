package com.netclass.library.server;

import java.io.IOException;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.net.LibraryTcpServer;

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
