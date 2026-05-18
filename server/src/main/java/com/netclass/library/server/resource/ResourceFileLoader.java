package com.netclass.library.server.resource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public final class ResourceFileLoader {

    private ResourceFileLoader() {
    }

    public static String loadAsText(String classpathRelativePath) throws IOException {
        if (classpathRelativePath == null || classpathRelativePath.isBlank()) {
            throw new IOException("empty storage path");
        }
        String path = classpathRelativePath.startsWith("/") ? classpathRelativePath.substring(1) : classpathRelativePath;
        try (InputStream in = ResourceFileLoader.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("resource not found on classpath: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    public static String loadAsDownloadBase64(String classpathRelativePath) throws IOException {
        return Base64.getEncoder().encodeToString(loadAsText(classpathRelativePath).getBytes(StandardCharsets.UTF_8));
    }
}
