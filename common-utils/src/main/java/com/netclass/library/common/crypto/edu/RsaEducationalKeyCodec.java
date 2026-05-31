package com.netclass.library.common.crypto.edu;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.Base64;

/**
 * 自写 RSA 密钥生成和 PEM/DER 编解码。
 *
 * <p>这个类不使用 KeyPairGenerator、KeyFactory、Signature 这些 RSA 成品工具。
 * 它自己生成 p、q，计算 n、phi、e、d，并且自己解析/编码 PKCS#8 私钥和 X.509 公钥。</p>
 */
public final class RsaEducationalKeyCodec {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final BigInteger ZERO = BigInteger.ZERO;
    private static final BigInteger ONE = BigInteger.ONE;
    private static final BigInteger E = BigInteger.valueOf(65537);
    private static final byte[] RSA_ALGORITHM_IDENTIFIER = new byte[] {
            0x30, 0x0d,
            0x06, 0x09, 0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x01,
            0x05, 0x00
    };

    private RsaEducationalKeyCodec() {
    }

    /** 自己生成 RSA 密钥对：p、q、n、phi、e、d 都在这里完成。 */
    public static KeyPair generateKeyPair(int bits) {
        int primeBits = bits / 2;
        BigInteger p;
        BigInteger q;
        BigInteger phi;
        do {
            // 1. 随机生成两个大素数 p、q。RSA 的安全性就依赖于 n 很难被分解回 p、q。
            p = BigInteger.probablePrime(primeBits, RANDOM);
            do {
                q = BigInteger.probablePrime(bits - primeBits, RANDOM);
            } while (p.equals(q));
            // 2. 欧拉函数 phi(n) = (p - 1) * (q - 1)。
            phi = p.subtract(ONE).multiply(q.subtract(ONE));
            // 3. e 必须和 phi 互素，否则后面求不出私钥指数 d。
        } while (!gcd(E, phi).equals(ONE));

        // 4. n 是公钥和私钥共同使用的模数。
        BigInteger n = p.multiply(q);
        // 5. d 是 e 在模 phi 意义下的乘法逆元，也就是 e * d ≡ 1 (mod phi)。
        BigInteger d = modInverse(E, phi);
        // 下面几个 CRT 参数用于标准 RSA 私钥格式编码，当前签名主流程主要使用 n 和 d。
        BigInteger dP = d.remainder(p.subtract(ONE));
        BigInteger dQ = d.remainder(q.subtract(ONE));
        BigInteger qInv = modInverse(q, p);

        EduRsaPublicKey publicKey = new EduRsaPublicKey(n, E);
        EduRsaPrivateKey privateKey = new EduRsaPrivateKey(n, E, d, p, q, dP, dQ, qInv);
        return new KeyPair(publicKey, privateKey);
    }

    /** 读取 PKCS#8 PEM 私钥并解析出 n、e、d 等 RSA 参数。 */
    public static PrivateKey loadPrivateKeyPem(String pem) {
        // PEM 是文本格式，先去掉 BEGIN/END 头尾并 Base64 解码成 DER 字节。
        byte[] pkcs8 = decodePem(pem, "PRIVATE KEY");
        // PKCS#8 外层结构：version + algorithmIdentifier + OCTET STRING(RSAPrivateKey)。
        DerReader outer = new DerReader(pkcs8);
        DerReader info = new DerReader(outer.readSequence());
        info.readInteger();
        info.readSequence();
        byte[] rsaPrivate = info.readOctetString();

        // RSAPrivateKey 内层结构里依次保存 n、e、d、p、q、dP、dQ、qInv。
        DerReader rsa = new DerReader(rsaPrivate);
        DerReader seq = new DerReader(rsa.readSequence());
        seq.readInteger();
        BigInteger n = seq.readInteger();
        BigInteger e = seq.readInteger();
        BigInteger d = seq.readInteger();
        BigInteger p = seq.readInteger();
        BigInteger q = seq.readInteger();
        BigInteger dP = seq.readInteger();
        BigInteger dQ = seq.readInteger();
        BigInteger qInv = seq.readInteger();
        return new EduRsaPrivateKey(n, e, d, p, q, dP, dQ, qInv);
    }

    /** 读取 X.509 PEM 公钥并解析出 n、e。 */
    public static PublicKey loadPublicKeyPem(String pem) {
        // X.509 公钥 PEM 解码后，里面是 SubjectPublicKeyInfo 结构。
        byte[] x509 = decodePem(pem, "PUBLIC KEY");
        DerReader outer = new DerReader(x509);
        DerReader spki = new DerReader(outer.readSequence());
        spki.readSequence();
        // BIT STRING 里才是真正的 RSAPublicKey(n, e)。
        byte[] bitString = spki.readBitString();

        DerReader rsa = new DerReader(bitString);
        DerReader seq = new DerReader(rsa.readSequence());
        BigInteger n = seq.readInteger();
        BigInteger e = seq.readInteger();
        return new EduRsaPublicKey(n, e);
    }

    /** 把私钥编码成标准 PKCS#8 PEM。 */
    public static String toPemPrivate(PrivateKey key) {
        if (!(key instanceof EduRsaPrivateKey rsa)) {
            throw new IllegalArgumentException("Edu RSA private key required");
        }
        return toPem("PRIVATE KEY", rsa.getEncoded());
    }

    /** 把公钥编码成标准 X.509 PEM。 */
    public static String toPemPublic(PublicKey key) {
        if (!(key instanceof EduRsaPublicKey rsa)) {
            throw new IllegalArgumentException("Edu RSA public key required");
        }
        return toPem("PUBLIC KEY", rsa.getEncoded());
    }

    /** 自写快速模幂：base^exponent mod modulus，用于 RSA 加解密/签名验签。 */
    public static BigInteger modPow(BigInteger base, BigInteger exponent, BigInteger modulus) {
        BigInteger result = ONE;
        BigInteger factor = base.mod(modulus);
        BigInteger exp = exponent;
        // 平方-乘法快速模幂：
        // 指数二进制从低位往高位扫，当前位是 1 就乘一次 factor；每轮 factor 自乘平方。
        while (exp.signum() > 0) {
            if (exp.testBit(0)) {
                result = result.multiply(factor).mod(modulus);
            }
            factor = factor.multiply(factor).mod(modulus);
            exp = exp.shiftRight(1);
        }
        return result;
    }

    /** 扩展欧几里得求乘法逆元：a * x ≡ 1 mod m，这里的 x 就是 RSA 私钥 d。 */
    public static BigInteger modInverse(BigInteger a, BigInteger m) {
        // 扩展欧几里得算法维护：
        // oldR = a * oldS + m * oldT。这里只需要 oldS，因为最终 oldS 就是 a 关于 m 的逆元。
        BigInteger oldR = a.mod(m);
        BigInteger r = m;
        BigInteger oldS = ONE;
        BigInteger s = ZERO;
        while (!r.equals(ZERO)) {
            BigInteger quotient = oldR.divide(r);
            // 更新余数，相当于普通辗转相除法的下一步。
            BigInteger tmpR = oldR.subtract(quotient.multiply(r));
            oldR = r;
            r = tmpR;

            // 同步更新系数 S，用来最后得到逆元。
            BigInteger tmpS = oldS.subtract(quotient.multiply(s));
            oldS = s;
            s = tmpS;
        }
        if (!oldR.equals(ONE)) {
            throw new ArithmeticException("inverse does not exist");
        }
        return oldS.mod(m);
    }

    private static BigInteger gcd(BigInteger a, BigInteger b) {
        // 普通辗转相除法求最大公约数，用于判断 e 和 phi 是否互素。
        BigInteger x = a.abs();
        BigInteger y = b.abs();
        while (!y.equals(ZERO)) {
            BigInteger t = x.remainder(y);
            x = y;
            y = t;
        }
        return x;
    }

    private static byte[] decodePem(String pem, String type) {
        if (pem == null || pem.isBlank()) {
            throw new IllegalArgumentException(type + " PEM is empty");
        }
        String normalized = pem
                .replace("-----BEGIN " + type + "-----", "")
                .replace("-----END " + type + "-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(normalized);
    }

    private static String toPem(String type, byte[] der) {
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(der);
        return "-----BEGIN " + type + "-----\n" + base64 + "\n-----END " + type + "-----\n";
    }

    private static byte[] encodePrivateKey(EduRsaPrivateKey key) {
        // 先编码传统 PKCS#1 RSAPrivateKey，再包进 PKCS#8 PrivateKeyInfo。
        byte[] rsaPrivate = derSequence(
                derInteger(ZERO),
                derInteger(key.n),
                derInteger(key.e),
                derInteger(key.d),
                derInteger(key.p),
                derInteger(key.q),
                derInteger(key.dP),
                derInteger(key.dQ),
                derInteger(key.qInv)
        );
        return derSequence(derInteger(ZERO), RSA_ALGORITHM_IDENTIFIER, derOctetString(rsaPrivate));
    }

    private static byte[] encodePublicKey(EduRsaPublicKey key) {
        // X.509 SubjectPublicKeyInfo = 算法标识 + BIT STRING(RSAPublicKey)。
        byte[] rsaPublic = derSequence(derInteger(key.n), derInteger(key.e));
        return derSequence(RSA_ALGORITHM_IDENTIFIER, derBitString(rsaPublic));
    }

    private static byte[] derSequence(byte[]... parts) {
        return der(0x30, concat(parts));
    }

    private static byte[] derInteger(BigInteger value) {
        return der(0x02, value.toByteArray());
    }

    private static byte[] derOctetString(byte[] value) {
        return der(0x04, value);
    }

    private static byte[] derBitString(byte[] value) {
        byte[] withUnusedBits = new byte[value.length + 1];
        System.arraycopy(value, 0, withUnusedBits, 1, value.length);
        return der(0x03, withUnusedBits);
    }

    private static byte[] der(int tag, byte[] value) {
        // DER TLV 编码：Tag + Length + Value。
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        writeLength(out, value.length);
        out.writeBytes(value);
        return out.toByteArray();
    }

    private static void writeLength(ByteArrayOutputStream out, int length) {
        // DER 长度小于 128 时用一个字节；更长时先写长度字节数，再写长度值。
        if (length < 128) {
            out.write(length);
            return;
        }
        int bytes = 0;
        int tmp = length;
        while (tmp > 0) {
            bytes++;
            tmp >>= 8;
        }
        out.write(0x80 | bytes);
        for (int i = bytes - 1; i >= 0; i--) {
            out.write((length >> (8 * i)) & 0xff);
        }
    }

    private static byte[] concat(byte[]... parts) {
        int len = 0;
        for (byte[] part : parts) {
            len += part.length;
        }
        byte[] out = new byte[len];
        int pos = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, out, pos, part.length);
            pos += part.length;
        }
        return out;
    }

    /** 自写 RSA 私钥对象，保存 n、e、d、p、q 等参数。 */
    public static final class EduRsaPrivateKey implements RSAPrivateKey {
        private final BigInteger n;
        private final BigInteger e;
        private final BigInteger d;
        private final BigInteger p;
        private final BigInteger q;
        private final BigInteger dP;
        private final BigInteger dQ;
        private final BigInteger qInv;

        EduRsaPrivateKey(
                BigInteger n,
                BigInteger e,
                BigInteger d,
                BigInteger p,
                BigInteger q,
                BigInteger dP,
                BigInteger dQ,
                BigInteger qInv
        ) {
            this.n = n;
            this.e = e;
            this.d = d;
            this.p = p;
            this.q = q;
            this.dP = dP;
            this.dQ = dQ;
            this.qInv = qInv;
        }

        @Override
        public BigInteger getPrivateExponent() {
            return d;
        }

        public BigInteger publicExponent() {
            return e;
        }

        @Override
        public BigInteger getModulus() {
            return n;
        }

        @Override
        public String getAlgorithm() {
            return "RSA";
        }

        @Override
        public String getFormat() {
            return "PKCS#8";
        }

        @Override
        public byte[] getEncoded() {
            return encodePrivateKey(this);
        }
    }

    /** 自写 RSA 公钥对象，保存 n 和 e。 */
    public static final class EduRsaPublicKey implements RSAPublicKey {
        private final BigInteger n;
        private final BigInteger e;

        EduRsaPublicKey(BigInteger n, BigInteger e) {
            this.n = n;
            this.e = e;
        }

        @Override
        public BigInteger getPublicExponent() {
            return e;
        }

        @Override
        public BigInteger getModulus() {
            return n;
        }

        @Override
        public String getAlgorithm() {
            return "RSA";
        }

        @Override
        public String getFormat() {
            return "X.509";
        }

        @Override
        public byte[] getEncoded() {
            return encodePublicKey(this);
        }
    }

    private static final class DerReader {
        private final byte[] data;
        private int pos;

        private DerReader(byte[] data) {
            this.data = data;
        }

        private byte[] readSequence() {
            return readValue(0x30);
        }

        private BigInteger readInteger() {
            return new BigInteger(1, readValue(0x02));
        }

        private byte[] readOctetString() {
            return readValue(0x04);
        }

        private byte[] readBitString() {
            byte[] value = readValue(0x03);
            if (value.length == 0 || value[0] != 0) {
                throw new IllegalArgumentException("unsupported bit string");
            }
            return Arrays.copyOfRange(value, 1, value.length);
        }

        private byte[] readValue(int expectedTag) {
            // 读取一个 DER TLV 节点，并校验 Tag 是否符合预期。
            if (pos >= data.length || (data[pos++] & 0xff) != expectedTag) {
                throw new IllegalArgumentException("DER tag mismatch");
            }
            int length = readLength();
            if (length < 0 || pos + length > data.length) {
                throw new IllegalArgumentException("DER length invalid");
            }
            byte[] value = Arrays.copyOfRange(data, pos, pos + length);
            pos += length;
            return value;
        }

        private int readLength() {
            int first = data[pos++] & 0xff;
            if (first < 128) {
                return first;
            }
            int count = first & 0x7f;
            int length = 0;
            for (int i = 0; i < count; i++) {
                length = (length << 8) | (data[pos++] & 0xff);
            }
            return length;
        }
    }
}
