package com.netclass.library.common.crypto.edu;

import java.math.BigInteger;
import java.util.Random;


public final class RsaCoreEducational {

    /** 默认公钥指数 */
    public static final BigInteger DEFAULT_E = BigInteger.valueOf(65537);

    private static final Random RNG = new Random();

    private RsaCoreEducational() {
    }

  /**
     * 密钥材料：含质数、n、φ(n)、e、d。
     */
    public record RsaKeyMaterial(
            BigInteger p,
            BigInteger q,
            BigInteger n,
            BigInteger phi,
            BigInteger e,
            BigInteger d
    ) {
        public BigInteger encrypt(BigInteger message) {
            return modPow(message, e, n);
        }

        public BigInteger decrypt(BigInteger ciphertext) {
            return modPow(ciphertext, d, n);
        }
    }

    /**
     * 生成质数 → n=pq → φ(n) → 选 e → 求 d。
     *
     * @param bitLength 每个质数大约位数（演示可用 16～32，勿用于生产）
     */
    public static RsaKeyMaterial generateKeyMaterial(int bitLength) {
        BigInteger p = generatePrime(bitLength);
        BigInteger q = generatePrime(bitLength);
        while (p.equals(q)) {
            q = generatePrime(bitLength);
        }
        BigInteger n = p.multiply(q);
        BigInteger phi = p.subtract(BigInteger.ONE).multiply(q.subtract(BigInteger.ONE));
        BigInteger e = choosePublicExponent(phi);
        BigInteger d = computePrivateExponent(e, phi);
        return new RsaKeyMaterial(p, q, n, phi, e, d);
    }

    /** 试除法判断是否为质数 */
    public static boolean isPrimeEducational(long candidate) {
        if (candidate < 2) {
            return false;
        }
        if (candidate == 2) {
            return true;
        }
        if (candidate % 2 == 0) {
            return false;
        }
        for (long i = 3; i * i <= candidate; i += 2) {
            if (candidate % i == 0) {
                return false;
            }
        }
        return true;
    }

    /** 生成指定长度的大质数（随机奇数 + 试除校验） */
    public static BigInteger generatePrime(int bitLength) {
        if (bitLength < 8) {
            throw new IllegalArgumentException("bitLength too small");
        }
        while (true) {
            BigInteger candidate = randomOddBigInteger(bitLength);
            if (isPrimeBigIntegerEducational(candidate)) {
                return candidate;
            }
        }
    }

    /** 大整数试除法判质数 */
    public static boolean isPrimeBigIntegerEducational(BigInteger n) {
        if (n.signum() <= 0) {
            return false;
        }
        if (n.equals(BigInteger.TWO)) {
            return true;
        }
        if (n.testBit(0) == false) {
            return false;
        }
        BigInteger limit = sqrtFloor(n);
        for (BigInteger i = BigInteger.valueOf(3); i.compareTo(limit) <= 0; i = i.add(BigInteger.TWO)) {
            if (n.mod(i).equals(BigInteger.ZERO)) {
                return false;
            }
        }
        return true;
    }

    private static BigInteger randomOddBigInteger(int bitLength) {
        BigInteger value = new BigInteger(bitLength, RNG);
        if (value.bitLength() < bitLength) {
            value = value.setBit(bitLength - 1);
        }
        return value.or(BigInteger.ONE);
    }

    private static BigInteger sqrtFloor(BigInteger n) {
        BigInteger x = n;
        BigInteger y = x.add(BigInteger.ONE).shiftRight(1);
        while (y.compareTo(x) < 0) {
            x = y;
            y = x.add(n.divide(x)).shiftRight(1);
        }
        return x;
    }

    /**
     * 选公钥指数 e：优先 65537，须满足 gcd(e, φ)=1。
     */
    public static BigInteger choosePublicExponent(BigInteger phi) {
        BigInteger[] candidates = {
                DEFAULT_E,
                BigInteger.valueOf(3),
                BigInteger.valueOf(17),
                BigInteger.valueOf(257)
        };
        for (BigInteger e : candidates) {
            if (e.compareTo(phi) < 0 && gcd(e, phi).equals(BigInteger.ONE)) {
                return e;
            }
        }
        throw new IllegalStateException("cannot choose e for phi=" + phi);
    }

    /**
     * 求私钥指数 d：d ≡ e⁻¹ (mod φ(n))，扩展欧几里得算法。
     */
    public static BigInteger computePrivateExponent(BigInteger e, BigInteger phi) {
        if (!gcd(e, phi).equals(BigInteger.ONE)) {
            throw new IllegalArgumentException("e and phi not coprime");
        }
        return modInverse(e, phi);
    }

    /** 模幂：base^exp mod mod（平方-乘算法） */
    public static BigInteger modPow(BigInteger base, BigInteger exp, BigInteger mod) {
        BigInteger result = BigInteger.ONE;
        BigInteger b = base.mod(mod);
        BigInteger e = exp;
        while (e.signum() > 0) {
            if (e.testBit(0)) {
                result = result.multiply(b).mod(mod);
            }
            b = b.multiply(b).mod(mod);
            e = e.shiftRight(1);
        }
        return result;
    }

    /** 最大公约数 */
    public static BigInteger gcd(BigInteger a, BigInteger b) {
        BigInteger x = a.abs();
        BigInteger y = b.abs();
        while (!y.equals(BigInteger.ZERO)) {
            BigInteger temp = y;
            y = x.mod(y);
            x = temp;
        }
        return x;
    }

    /**
     * 模逆元：返回 x 使得 (a * x) mod m == 1。
     */
    public static BigInteger modInverse(BigInteger a, BigInteger m) {
        BigInteger t = BigInteger.ZERO;
        BigInteger newT = BigInteger.ONE;
        BigInteger r = m;
        BigInteger newR = a.mod(m);
        while (!newR.equals(BigInteger.ZERO)) {
            BigInteger q = r.divide(newR);
            BigInteger tempT = t;
            t = newT;
            newT = tempT.subtract(q.multiply(newT));
            BigInteger tempR = r;
            r = newR;
            newR = tempR.subtract(q.multiply(newR));
        }
        if (!r.equals(BigInteger.ONE)) {
            throw new IllegalArgumentException("not invertible");
        }
        if (t.signum() < 0) {
            t = t.add(m);
        }
        return t;
    }
}
