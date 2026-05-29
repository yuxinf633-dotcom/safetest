package com.netclass.library.common.crypto.edu;

import com.netclass.library.common.crypto.DesCbcPkcs5;
import com.netclass.library.common.crypto.RsaDigitalSignature;

import java.math.BigInteger;
import java.security.KeyPair;
import java.util.HexFormat;

/**
 * 密码学课堂演示入口：展示自实现的 DES/RSA 基础逻辑。
 *
 * <p>运行方式（项目根目录）：</p>
 * <pre>
 * mvn -pl common-utils exec:java -Dexec.mainClass=com.netclass.library.common.crypto.edu.CryptoLabDemo
 * </pre>
 *
 * <p><b>注意</b>：Kerberos 业务仍使用 JDK 的 {@link DesCbcPkcs5} 与 {@link RsaDigitalSignature}，
 * 本类仅供老师检查 S 盒、轮函数、RSA 求 n/e/d 时使用。</p>
 */
public final class CryptoLabDemo {

    private CryptoLabDemo() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("========== 1. DES 教学实现（S 盒 + " + DesCoreEducational.ROUNDS + " 轮）==========");
        demoDes();

        System.out.println();
        System.out.println("========== 2. RSA 教学实现（质数 p/q、n、e、求 d）==========");
        demoRsa();

        System.out.println();
        System.out.println("========== 3. 业务路径说明（实际联调仍走 JDK）==========");
        System.out.println("  SessionCrypto / DesCbcPkcs5  → Cipher.getInstance(\"DES/CBC/PKCS5Padding\")");
        System.out.println("  RsaDigitalSignature          → Signature.getInstance(\"SHA256withRSA\")");
        System.out.println("  本演示包 crypto.edu.*        → 仅课堂展示，不参与 AS/TGS/AP 报文");
    }

    private static void demoDes() {
        byte[] key = HexFormat.of().parseHex("0123456789abcdef");
        byte[] plain = "NETCLASS".getBytes(java.nio.charset.StandardCharsets.UTF_8);

        byte[] eduCipher = DesCoreEducational.encryptBlock(plain, key);
        byte[] eduPlain = DesCoreEducational.decryptBlock(eduCipher, key);

        System.out.println("明文(8B)   : " + HexFormat.of().formatHex(plain));
        System.out.println("密钥(8B)   : " + HexFormat.of().formatHex(key));
        System.out.println("教学密文   : " + HexFormat.of().formatHex(eduCipher));
        System.out.println("教学解密   : " + new String(eduPlain, java.nio.charset.StandardCharsets.UTF_8));
        System.out.println("第1轮子密钥: " + DesCoreEducational.subkeyHex(key, 1));
        System.out.println("S1 盒示例  : 输入6位=0b011011(27) → 输出4位=" + DesCoreEducational.sBoxLookup(0, 27)
                + " （见 DesCoreEducational.sBoxLookup）");
    }

    private static void demoRsa() throws Exception {
        RsaCoreEducational.RsaKeyMaterial km = RsaCoreEducational.generateKeyMaterial(32);
        BigInteger message = BigInteger.valueOf(42);

        System.out.println("质数 p     : " + km.p());
        System.out.println("质数 q     : " + km.q());
        System.out.println("模数 n=pq  : " + km.n());
        System.out.println("φ(n)       : " + km.phi());
        System.out.println("公钥 e     : " + km.e());
        System.out.println("私钥 d     : " + km.d() + "  （扩展欧几里得求 e⁻¹ mod φ）");
        BigInteger cipher = km.encrypt(message);
        BigInteger recovered = km.decrypt(cipher);
        System.out.println("明文 m     : " + message);
        System.out.println("密文 c=m^e: " + cipher);
        System.out.println("解密 m=c^d: " + recovered);

        System.out.println("--- 对比：业务 AP 仍用 JDK 生成密钥 ---");
        KeyPair jdkPair = RsaDigitalSignature.generateKeyPair();
        System.out.println("JDK 公钥 PEM 前 40 字符: "
                + RsaDigitalSignature.toPemPublic(jdkPair.getPublic()).substring(0, 40).replace('\n', ' ') + "...");
    }
}
