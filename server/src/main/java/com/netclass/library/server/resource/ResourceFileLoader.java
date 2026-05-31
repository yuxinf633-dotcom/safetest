package com.netclass.library.server.resource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 电子资源文件读取工具。
 *
 * <p>下载电子资源时，服务端会从 classpath 读取文本文件，再放进 AP 响应。</p>
 */
public final class ResourceFileLoader {

    /** 工具类不允许实例化。 */
    private ResourceFileLoader() {
    }

    /** 从 classpath 读取文本资源。 */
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

    /** 读取文本资源并转成 Base64，方便放入 JSON 响应。 */
    public static String loadAsDownloadBase64(String classpathRelativePath) throws IOException {
        return Base64.getEncoder().encodeToString(loadAsText(classpathRelativePath).getBytes(StandardCharsets.UTF_8));
    }
}
