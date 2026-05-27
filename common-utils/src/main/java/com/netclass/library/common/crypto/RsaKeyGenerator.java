package com.netclass.library.common.crypto;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;

/**
 * Generates RSA key pairs for lab users and the library server.
 * Usage: mvn -pl common-utils exec:java -Dexec.mainClass=com.netclass.library.common.crypto.RsaKeyGenerator
 */
public final class RsaKeyGenerator {

    private RsaKeyGenerator() {
    }

    public static void main(String[] args) throws Exception {
        Path outDir = Path.of(args.length > 0 ? args[0] : "target/rsa-keys");
        Files.createDirectories(outDir);

        writePair(outDir, "server");
        for (String userId : new String[]{"20260001", "20260002", "ADMIN_01"}) {
            writePair(outDir, userId);
        }
        System.out.println("RSA keys written to " + outDir.toAbsolutePath());
    }

    private static void writePair(Path outDir, String name) throws Exception {
        KeyPair pair = RsaDigitalSignature.generateKeyPair();
        Files.writeString(outDir.resolve(name + "-private.pem"), RsaDigitalSignature.toPemPrivate(pair.getPrivate()));
        Files.writeString(outDir.resolve(name + "-public.pem"), RsaDigitalSignature.toPemPublic(pair.getPublic()));
    }
}
