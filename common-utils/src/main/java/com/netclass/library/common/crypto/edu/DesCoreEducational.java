package com.netclass.library.common.crypto.edu;

import java.util.Arrays;

/**
 * DES 教学演示：完整 S 盒 + 16 轮 Feistel（不调用 {@link javax.crypto.Cipher}）。
 *
 * <p><b>仅用于课堂展示</b>：单块 64 位 ECB 逻辑，说明 IP、子密钥、S 盒、P 置换与轮函数。
 * 业务加解密由 {@link com.netclass.library.common.crypto.DesCbcPkcs5} 分块调用本类，不依赖 JDK Cipher。</p>
 *
 * <p>说明：标准 DES 为 <b>16 轮</b> Feistel；部分课件简称为「多轮/十轮」示意，此处按 FIPS-46 实现 16 轮。</p>
 */
public final class DesCoreEducational {

    /** 标准 DES Feistel 轮数 */
    public static final int ROUNDS = 16;

    private static final int[] IP = {
            58, 50, 42, 34, 26, 18, 10, 2, 60, 52, 44, 36, 28, 20, 12, 4,
            62, 54, 46, 38, 30, 22, 14, 6, 64, 56, 48, 40, 32, 24, 16, 8,
            57, 49, 41, 33, 25, 17, 9, 1, 59, 51, 43, 35, 27, 19, 11, 3,
            61, 53, 45, 37, 29, 21, 13, 5, 63, 55, 47, 39, 31, 23, 15, 7
    };

    private static final int[] FP = {
            40, 8, 48, 16, 56, 24, 64, 32, 39, 7, 47, 15, 55, 23, 63, 31,
            38, 6, 46, 14, 54, 22, 62, 30, 37, 5, 45, 13, 53, 21, 61, 29,
            36, 4, 44, 12, 52, 20, 60, 28, 35, 3, 43, 11, 51, 19, 59, 27,
            34, 2, 42, 10, 50, 18, 58, 26, 33, 1, 41, 9, 49, 17, 57, 25
    };

    private static final int[] E = {
            32, 1, 2, 3, 4, 5, 4, 5, 6, 7, 8, 9, 8, 9, 10, 11, 12, 13,
            12, 13, 14, 15, 16, 17, 16, 17, 18, 19, 20, 21, 20, 21, 22, 23, 24, 25,
            24, 25, 26, 27, 28, 29, 28, 29, 30, 31, 32, 1
    };

    private static final int[] P = {
            16, 7, 20, 21, 29, 12, 28, 17, 1, 15, 23, 26, 5, 18, 31, 10,
            2, 8, 24, 14, 32, 27, 3, 9, 19, 13, 30, 6, 22, 11, 4, 25
    };

    private static final int[] PC1 = {
            57, 49, 41, 33, 25, 17, 9, 1, 58, 50, 42, 34, 26, 18, 10, 2,
            59, 51, 43, 35, 27, 19, 11, 3, 60, 52, 44, 36, 63, 55, 47, 39,
            31, 23, 15, 7, 62, 54, 46, 38, 30, 22, 14, 6, 61, 53, 45, 37,
            29, 21, 13, 5, 28, 20, 12, 4
    };

    private static final int[] PC2 = {
            14, 17, 11, 24, 1, 5, 3, 28, 15, 6, 21, 10, 23, 19, 12, 4,
            26, 8, 16, 7, 27, 20, 13, 2, 41, 52, 31, 37, 47, 55, 30, 40,
            51, 45, 33, 48, 44, 49, 39, 56, 34, 53, 46, 42, 50, 36, 29, 32
    };

    private static final int[] SHIFTS = {1, 1, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2, 2, 2, 2, 1};

    private static final int[][] S = {
            {
                    14, 4, 13, 1, 2, 15, 11, 8, 3, 10, 6, 12, 5, 9, 0, 7,
                    0, 15, 7, 4, 14, 2, 13, 1, 10, 6, 12, 11, 9, 5, 3, 8,
                    4, 1, 14, 8, 13, 6, 2, 11, 15, 12, 9, 7, 3, 10, 5, 0,
                    15, 12, 8, 2, 4, 9, 1, 7, 5, 11, 3, 14, 10, 0, 6, 13
            },
            {
                    15, 1, 8, 14, 6, 11, 3, 4, 9, 7, 2, 13, 12, 0, 5, 10,
                    3, 13, 4, 7, 15, 2, 8, 14, 12, 0, 1, 10, 6, 9, 11, 5,
                    0, 14, 7, 11, 10, 4, 13, 1, 5, 8, 12, 6, 9, 3, 2, 15,
                    13, 8, 10, 1, 3, 15, 4, 2, 11, 6, 7, 12, 0, 5, 14, 9
            },
            {
                    10, 0, 9, 14, 6, 3, 15, 5, 1, 13, 12, 7, 11, 4, 2, 8,
                    13, 7, 0, 9, 3, 4, 6, 10, 2, 8, 5, 14, 12, 11, 15, 1,
                    13, 6, 4, 9, 8, 15, 3, 0, 11, 1, 2, 12, 5, 10, 14, 7,
                    1, 10, 13, 0, 6, 9, 8, 7, 4, 15, 14, 3, 11, 5, 2, 12
            },
            {
                    7, 13, 14, 3, 0, 6, 9, 10, 1, 2, 8, 5, 11, 12, 4, 15,
                    13, 8, 11, 5, 6, 15, 0, 3, 4, 7, 2, 12, 1, 10, 14, 9,
                    10, 6, 9, 0, 12, 11, 7, 13, 15, 1, 3, 14, 5, 2, 8, 4,
                    3, 15, 0, 6, 10, 1, 13, 8, 9, 4, 5, 11, 12, 7, 2, 14
            },
            {
                    2, 12, 4, 1, 7, 10, 11, 6, 8, 5, 3, 15, 13, 0, 14, 9,
                    14, 11, 2, 12, 4, 7, 13, 1, 5, 0, 15, 10, 3, 9, 8, 6,
                    4, 2, 1, 11, 10, 13, 7, 8, 15, 9, 12, 5, 6, 3, 0, 14,
                    11, 8, 12, 7, 1, 14, 2, 13, 6, 15, 0, 9, 10, 4, 5, 3
            },
            {
                    12, 1, 10, 15, 9, 2, 6, 8, 0, 13, 3, 4, 14, 7, 5, 11,
                    10, 15, 4, 2, 7, 12, 9, 5, 6, 1, 13, 14, 0, 11, 3, 8,
                    9, 14, 15, 5, 2, 8, 12, 3, 7, 0, 4, 10, 1, 13, 11, 6,
                    4, 3, 2, 12, 9, 5, 15, 10, 11, 14, 1, 7, 6, 0, 8, 13
            },
            {
                    4, 11, 2, 14, 15, 0, 8, 13, 3, 12, 9, 7, 5, 10, 6, 1,
                    13, 0, 11, 7, 4, 9, 1, 10, 14, 3, 5, 12, 2, 15, 8, 6,
                    1, 4, 11, 13, 12, 3, 7, 14, 10, 15, 6, 8, 0, 5, 9, 2,
                    6, 11, 13, 8, 1, 4, 10, 7, 9, 5, 0, 15, 14, 2, 3, 12
            },
            {
                    13, 2, 8, 4, 6, 15, 11, 1, 10, 9, 3, 14, 5, 0, 12, 7,
                    1, 15, 13, 8, 10, 3, 7, 4, 12, 5, 6, 11, 0, 14, 9, 2,
                    7, 11, 4, 1, 9, 12, 14, 2, 0, 6, 10, 13, 15, 3, 5, 8,
                    2, 1, 14, 7, 4, 10, 8, 13, 15, 12, 9, 0, 3, 5, 6, 11
            }
    };

    private DesCoreEducational() {
    }

    /**
     * 加密单个 64 位块（8 字节）。
     */
    public static byte[] encryptBlock(byte[] block8, byte[] key8) {
        validate(block8, key8);
        int[] bits = permute(bytesToBits(block8), IP);
        int[][] subkeys = generateSubkeys(key8);
        int[] left = Arrays.copyOfRange(bits, 0, 32);
        int[] right = Arrays.copyOfRange(bits, 32, 64);
        for (int round = 0; round < ROUNDS; round++) {
            //先把旧的右半部分保存下来。
            int[] previousRight = right;
            //新 R = 旧 L XOR F(旧 R, 本轮子密钥)
            right = xorBits(left, feistel(right, subkeys[round]));
            //新 L = 旧 R
            left = previousRight;
        }
        int[] combined = new int[64];
        System.arraycopy(right, 0, combined, 0, 32);
        System.arraycopy(left, 0, combined, 32, 32);    //最终的右半部分放前面，左半部分放后面
        return bitsToBytes(permute(combined, FP));
    }

    /**
     * 解密单个 64 位块（子密钥逆序使用）。
     */
    public static byte[] decryptBlock(byte[] block8, byte[] key8) {
        validate(block8, key8);
        int[] bits = permute(bytesToBits(block8), IP);
        int[][] subkeys = generateSubkeys(key8);
        int[] left = Arrays.copyOfRange(bits, 0, 32);
        int[] right = Arrays.copyOfRange(bits, 32, 64);
        for (int round = ROUNDS - 1; round >= 0; round--) {
            int[] previousRight = right;
            right = xorBits(left, feistel(right, subkeys[round]));
            left = previousRight;
        }
        int[] combined = new int[64];
        System.arraycopy(right, 0, combined, 0, 32);
        System.arraycopy(left, 0, combined, 32, 32);
        return bitsToBytes(permute(combined, FP));
    }

    /**
     *
     *
     * @param boxIndex 0～7 对应 S1～S8
     * @param sixBits  0～63
     */
    //查s盒，首尾两位，算行号；中间四位，算列号
    public static int sBoxLookup(int boxIndex, int sixBits) {
        if (boxIndex < 0 || boxIndex > 7) {
            throw new IllegalArgumentException("boxIndex must be 0..7");
        }
        sixBits &= 0x3F;
        int row = ((sixBits & 0b100000) >> 4) | (sixBits & 1);
        int col = (sixBits >> 1) & 0xF;
        return S[boxIndex][row * 16 + col];
    }

    /**
     * 返回第 round（1～16）轮子密钥的 48 位十六进制摘要。
     */
    //
    public static String subkeyHex(byte[] key8, int roundOneBased) {
        if (roundOneBased < 1 || roundOneBased > ROUNDS) {
            throw new IllegalArgumentException("round must be 1.." + ROUNDS);
        }
        int[][] subkeys = generateSubkeys(key8);
        return bits48ToHex(subkeys[roundOneBased - 1]);
    }

    //轮函数 F
    private static int[] feistel(int[] right32, int[] subkey48) {
        int[] expanded = permute(right32, E);
        int[] mixed = xorBits(expanded, subkey48);
        int[] sOutput = new int[32];
        for (int i = 0; i < 8; i++) {
            int chunk = bitsToInt(mixed, i * 6, 6);
            int val = sBoxLookup(i, chunk);
            intToBits(val, sOutput, i * 4);
        }
        return permute(sOutput, P); //输出32 位结果
    }

    //生成子密钥
    //代码先把 8 字节密钥转成 64 位，再通过 PC1 置换得到 56 位，分成 C 和 D 两个 28 位部分。
    //c0/d0第 1 轮左移 成c1/d1。合并成 56 位 C1D1。PC2 置换56 位 → 48 位，得到 第 1 轮子密钥 K1。
    // 每一轮按照 SHIFTS 做循环左移，然后把 C 和 D 合并，再通过 PC2 置换压缩成 48 位，作为该轮子密钥。一共生成 16 个子密钥。
    private static int[][] generateSubkeys(byte[] key8) {
        int[] keyBits = permute(bytesToBits(key8), PC1);
        int[] c = Arrays.copyOfRange(keyBits, 0, 28);
        int[] d = Arrays.copyOfRange(keyBits, 28, 56);
        int[][] subkeys = new int[ROUNDS][48];
        for (int round = 0; round < ROUNDS; round++) {
            c = leftShift28(c, SHIFTS[round]);
            d = leftShift28(d, SHIFTS[round]);
            int[] cd = new int[56];
            System.arraycopy(c, 0, cd, 0, 28);
            System.arraycopy(d, 0, cd, 28, 28);
            subkeys[round] = permute(cd, PC2);
        }
        return subkeys;
    }

    private static int[] leftShift28(int[] half, int shifts) {
        int[] out = Arrays.copyOf(half, half.length);
        for (int s = 0; s < shifts; s++) {
            int first = out[0];
            System.arraycopy(out, 1, out, 0, 27);
            out[27] = first;
        }
        return out;
    }

    private static int[] permute(int[] input, int[] table) {
        int[] out = new int[table.length];
        for (int i = 0; i < table.length; i++) {
            out[i] = input[table[i] - 1];
        }
        return out;
    }

    private static int[] xorBits(int[] a, int[] b) {
        int[] out = new int[a.length];
        for (int i = 0; i < a.length; i++) {
            out[i] = a[i] ^ b[i];
        }
        return out;
    }

    private static int[] bytesToBits(byte[] bytes) {
        int[] bits = new int[bytes.length * 8];
        for (int i = 0; i < bytes.length; i++) {
            for (int j = 0; j < 8; j++) {
                bits[i * 8 + j] = (bytes[i] >> (7 - j)) & 1;
            }
        }
        return bits;
    }

    private static byte[] bitsToBytes(int[] bits) {
        byte[] bytes = new byte[bits.length / 8];
        for (int i = 0; i < bytes.length; i++) {
            int value = 0;
            for (int j = 0; j < 8; j++) {
                value = (value << 1) | bits[i * 8 + j];
            }
            bytes[i] = (byte) value;
        }
        return bytes;
    }

    private static int bitsToInt(int[] bits, int offset, int length) {
        int value = 0;
        for (int i = 0; i < length; i++) {
            value = (value << 1) | bits[offset + i];
        }
        return value;
    }

    private static void intToBits(int value, int[] bits, int offset) {
        for (int i = 3; i >= 0; i--) {
            bits[offset + i] = value & 1;
            value >>= 1;
        }
    }

    private static String bits48ToHex(int[] bits48) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 48; i += 4) {
            sb.append(Integer.toHexString(bitsToInt(bits48, i, 4)));
        }
        return sb.toString();
    }

    private static void validate(byte[] block8, byte[] key8) {
        if (block8 == null || block8.length != 8) {
            throw new IllegalArgumentException("block must be 8 bytes");
        }
        if (key8 == null || key8.length != 8) {
            throw new IllegalArgumentException("key must be 8 bytes");
        }
    }
}
