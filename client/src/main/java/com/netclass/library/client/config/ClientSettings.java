/**
 * ClientSettings - 客户端配置管理类
 * 
 * 功能：
 * 1. 加载 application.properties 和 application-local.properties 配置文件
 * 2. 解析所有配置项为Java类型（整数、布尔、字符串等）
 * 3. 提供配置项的访问方法
 * 4. 管理网络故障模拟参数
 * 5. 管理Kerberos协议密钥
 * 6. 管理 RSA 密钥路径与 Server 公钥（双向不可否认）
 * 
 * 设计模式：不可变对象（所有字段为final，只有getter方法）
 */
package com.netclass.library.client.config;

import com.netclass.library.common.net.NetworkChaos;
import com.netclass.library.common.crypto.RsaDigitalSignature;
import com.netclass.library.common.crypto.RsaKeyResources;
import com.netclass.library.common.packet.HeaderMac;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * 客户端配置类 - 不可变对象
 * 从配置文件加载所有运行时参数
 */
public final class ClientSettings {

    // ========== 配置字段 ==========
    // 网络连接配置
    private final String kdcHost;        // KDC服务器地址
    private final int kdcPort;           // KDC服务端口
    private final String libraryHost;    // Library服务器地址
    private final int libraryPort;       // Library服务端口
    
    // 超时配置
    private final int connectTimeoutMs;  // TCP连接超时（毫秒）
    private final int readTimeoutMs;     // 读取响应超时（毫秒）
    
    // 重试配置
    private final int retryMax;          // 最大重试次数
    private final List<Long> retryDelaysMs;  // 每次重试的延迟时间列表
    
    // 协议配置
    private final int frameMaxBytes;     // 最大帧大小（防止恶意大包）
    private final boolean mockEnabled;   // 模拟模式（不实际发送请求）
    private final byte[] protocolKey;    // 协议密钥（32字节，用于加密）
    
    // 网络故障模拟（联调用）
    private final NetworkChaos networkChaos;  // 丢包和延迟模拟
    
    // 业务配置
    private final boolean stAutoRenew;   // ST过期时自动续租

    // RSA 双向不可否认（AP 数字签名）
    private final Path rsaKeysDirectory;              // 用户 RSA 私钥目录
    private final PublicKey libraryServerPublicKey;   // Server 公钥（验 AP_REP 签名）

    /**
     * 私有构造函数 - 使用Builder模式或直接构造
     * 所有字段都是final，构造后不可修改
     */
    private ClientSettings(
            String kdcHost,
            int kdcPort,
            String libraryHost,
            int libraryPort,
            int connectTimeoutMs,
            int readTimeoutMs,
            int retryMax,
            List<Long> retryDelaysMs,
            int frameMaxBytes,
            boolean mockEnabled,
            byte[] protocolKey,
            NetworkChaos networkChaos,
            boolean stAutoRenew,
            Path rsaKeysDirectory,
            PublicKey libraryServerPublicKey
    ) {
        this.kdcHost = kdcHost;
        this.kdcPort = kdcPort;
        this.libraryHost = libraryHost;
        this.libraryPort = libraryPort;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.retryMax = retryMax;
        this.retryDelaysMs = retryDelaysMs;
        this.frameMaxBytes = frameMaxBytes;
        this.mockEnabled = mockEnabled;
        this.protocolKey = protocolKey;
        this.networkChaos = networkChaos;
        this.stAutoRenew = stAutoRenew;
        this.rsaKeysDirectory = rsaKeysDirectory;
        this.libraryServerPublicKey = libraryServerPublicKey;
    }

    /**
     * 加载配置文件（静态工厂方法）
     * 加载顺序：
     * 1. 先加载 application.properties（默认配置）
     * 2. 再加载 application-local.properties（本地覆盖配置）
     * 
     * 这样允许开发人员在本地覆盖配置而不影响版本控制
     * 
     * @return ClientSettings实例
     * @throws IOException 配置文件读取失败
     */
    public static ClientSettings load() throws IOException {
        // 创建Properties对象
        Properties p = new Properties();
        
        // 步骤1: 加载默认配置文件（classpath根目录）
        try (InputStream in = ClientSettings.class.getClassLoader()
                .getResourceAsStream("application.properties")) {
            if (in != null) {
                p.load(in);  // 加载默认配置
            }
        }
        
        // 步骤2: 加载本地覆盖配置文件（优先级更高）
        // 这个文件通常在 .gitignore 中，用于本地开发环境
        try (InputStream in = ClientSettings.class.getClassLoader()
                .getResourceAsStream("application-local.properties")) {
            if (in != null) {
                p.load(in);  // 覆盖默认配置
            }
        }

        // 解析网络故障模拟参数
        int retryMax = Integer.parseInt(p.getProperty("retry.max", "1"));
        double dropProb = Double.parseDouble(p.getProperty("network.drop.probability", "0.10"));
        long delayMs = Long.parseLong(p.getProperty("network.extra.delay.ms", "0"));

        // 步骤3: 加载 RSA 配置（用户私钥目录 + Server 公钥 PEM）
        Path rsaKeysDir = Path.of(p.getProperty("client.rsa.keys.dir", "rsa-keys")).toAbsolutePath();
        String serverPublicPem = readPem(p, "library.server.rsa.public.pem.path", "rsa-keys/server-public.pem");
        PublicKey serverPublicKey;
        try {
            serverPublicKey = RsaDigitalSignature.loadPublicKeyPem(serverPublicPem);
        } catch (GeneralSecurityException e) {
            throw new IOException("Invalid library server RSA public key", e);
        }

        // 创建并返回ClientSettings实例
        return new ClientSettings(
                // KDC配置
                p.getProperty("kdc.host", "192.168.234.224"),
                Integer.parseInt(p.getProperty("kdc.port", "8888")),
                
                // Library Server配置
                p.getProperty("library.host", "192.168.234.1"),
                Integer.parseInt(p.getProperty("library.port", "9999")),
                
                // 超时配置
                Integer.parseInt(p.getProperty("connect.timeout.ms", "8000")),
                Integer.parseInt(p.getProperty("read.timeout.ms", "20000")),
                
                // 重试配置
                retryMax,
                parseDelays(p.getProperty("retry.delays.ms", "3000"), retryMax),
                
                // 帧大小限制
                Integer.parseInt(p.getProperty("frame.max.bytes", "1048576")),
                
                // 模拟模式
                Boolean.parseBoolean(p.getProperty("client.mock.enabled", "false")),
                
                // 协议密钥（32字节十六进制字符串）
                HeaderMac.parseProtocolKeyHex(p.getProperty(
                        "protocol.key.hex",
                        "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90")),
                
                // 网络故障模拟
                new NetworkChaos(dropProb, delayMs),
                
                // ST自动续租
                Boolean.parseBoolean(p.getProperty("client.st.auto.renew", "true")),

                // RSA 双向不可否认
                rsaKeysDir,
                serverPublicKey
        );
    }

    /**
     * 读取 PEM 密钥文件
     * 支持 classpath: 前缀、绝对/相对文件路径，否则从 classpath 默认资源加载
     */
    private static String readPem(Properties p, String propertyKey, String defaultResource) throws IOException {
        String configured = p.getProperty(propertyKey, "").trim();
        if (!configured.isBlank()) {
            if (configured.startsWith("classpath:")) {
                return RsaKeyResources.readClasspathPem(configured.substring("classpath:".length()));
            }
            Path file = Path.of(configured);
            if (java.nio.file.Files.isRegularFile(file)) {
                return java.nio.file.Files.readString(file, StandardCharsets.UTF_8);
            }
            // 非 classpath: 且磁盘上不存在时，按 resources 路径加载（避免工作目录不同导致启动失败）
            return RsaKeyResources.readClasspathPem(configured.replace('\\', '/'));
        }
        return RsaKeyResources.readClasspathPem(defaultResource);
    }

    /**
     * 解析重试延迟配置
     * 支持：
     * 1. 单个值：所有重试使用相同延迟
     * 2. 多个值：每次重试使用不同的延迟（逗号分隔）
     * 
     * 例如：
     * - "3000" → 每次重试延迟3000ms
     * - "1000,2000,3000" → 第1次重试1000ms，第2次2000ms，第3次3000ms
     * 
     * @param csv 逗号分隔的延迟值字符串
     * @param retryMax 最大重试次数
     * @return 延迟列表（长度等于retryMax）
     */
    private static List<Long> parseDelays(String csv, int retryMax) {
        List<Long> out = new ArrayList<>();
        
        // 解析CSV字符串
        if (csv != null && !csv.isBlank()) {
            for (String part : csv.split(",")) {
                String t = part.trim();
                if (!t.isEmpty()) {
                    out.add(Long.parseLong(t));
                }
            }
        }
        
        // 如果解析的延迟数量不足，用最后一个值填充
        while (out.size() < retryMax) {
            out.add(out.isEmpty() ? 500L : out.get(out.size() - 1));
        }
        
        // 如果解析的延迟数量过多，截断
        if (out.size() > retryMax) {
            return new ArrayList<>(out.subList(0, retryMax));
        }
        
        return out;
    }

    // ========== Getter方法 ==========
    
    /**
     * 获取KDC服务器地址
     */
    public String kdcHost() {
        return kdcHost;
    }

    /**
     * 获取KDC服务端口
     */
    public int kdcPort() {
        return kdcPort;
    }

    /**
     * 获取Library服务器地址
     */
    public String libraryHost() {
        return libraryHost;
    }

    /**
     * 获取Library服务端口
     */
    public int libraryPort() {
        return libraryPort;
    }

    /**
     * 获取连接超时时间（毫秒）
     */
    public int connectTimeoutMs() {
        return connectTimeoutMs;
    }

    /**
     * 获取读取超时时间（毫秒）
     * 注意：因为业务可能耗时数秒，这个值设得比较大
     */
    public int readTimeoutMs() {
        return readTimeoutMs;
    }

    /**
     * 获取最大重试次数
     */
    public int retryMax() {
        return retryMax;
    }

    /**
     * 获取每次重试的延迟时间列表
     */
    public List<Long> retryDelaysMs() {
        return retryDelaysMs;
    }

    /**
     * 获取最大帧大小（字节）
     * 防止接收恶意超大包导致内存溢出
     */
    public int frameMaxBytes() {
        return frameMaxBytes;
    }

    /**
     * 是否启用模拟模式
     * true: 不发送真实网络请求，返回模拟数据（用于离线演示）
     * false: 真实的网络通信
     */
    public boolean mockEnabled() {
        return mockEnabled;
    }

    /**
     * 获取协议密钥（32字节）
     * 用于Kerberos消息的加密和解密
     * 必须与KDC和Library Server保持一致
     */
    public byte[] protocolKey() {
        return protocolKey;
    }

    /**
     * 获取网络故障模拟器
     * 用于模拟丢包和延迟，测试客户端的容错能力
     */
    public NetworkChaos networkChaos() {
        return networkChaos;
    }

    /**
     * 是否启用ST自动续租
     * true: ST过期时自动向KDC申请新的ST并重试请求
     * false: ST过期时直接返回错误
     */
    public boolean stAutoRenew() {
        return stAutoRenew;
    }

    /**
     * 用户 RSA 私钥目录（注册时写入；演示账号见 classpath rsa-keys/）
     */
    public Path rsaKeysDirectory() {
        return rsaKeysDirectory;
    }

    /**
     * Library Server 公钥，用于验证 AP_REP 中的 serverSignature
     */
    public PublicKey libraryServerPublicKey() {
        return libraryServerPublicKey;
    }
}