package com.netclass.library.common.crypto;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Loads PEM material bundled on the classpath (lab seed keys). */
public final class RsaKeyResources {

    private RsaKeyResources() {
    }

    public static String readClasspathPem(String resourcePath) {
        try (InputStream in = RsaKeyResources.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IllegalStateException("Missing classpath resource: " + resourcePath);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read " + resourcePath, e);
        }
    }
}
