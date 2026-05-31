package com.netclass.library.server.security;

import com.netclass.library.common.crypto.RsaKeyResources;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 用户 RSA 公钥仓库。
 *
 * <p>服务端验证客户端签名时，需要先根据 userId 找到该用户注册时保存的公钥。</p>
 */
public interface UserPublicKeyRepository {

    /** 根据用户 ID 查询其登记的 RSA 公钥 PEM。 */
    Optional<String> findPublicKeyPem(String userId);

    /** 有数据库配置时读 kdc_user_credentials；否则使用内存种子公钥。 */
    static UserPublicKeyRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcUserPublicKeyRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryUserPublicKeyRepository();
    }

    /**
     * 内存版用户公钥仓库。
     *
     * <p>用于没有数据库时的演示账号验签，公钥和客户端资源目录里的私钥配套。</p>
     */
    final class InMemoryUserPublicKeyRepository implements UserPublicKeyRepository {
        private static final Map<String, String> KEYS = Map.of(
                "20260001", RsaKeyResources.readClasspathPem("rsa-seed/20260001-public.pem"),
                "20260002", RsaKeyResources.readClasspathPem("rsa-seed/20260002-public.pem"),
                "ADMIN_01", RsaKeyResources.readClasspathPem("rsa-seed/ADMIN_01-public.pem")
        );
        private final Map<String, String> dynamic = new ConcurrentHashMap<>();

        /** 先查运行期注册公钥，再查预置演示账号公钥。 */
        @Override
        public Optional<String> findPublicKeyPem(String userId) {
            if (userId == null) {
                return Optional.empty();
            }
            String pem = dynamic.get(userId);
            if (pem == null) {
                pem = KEYS.get(userId);
            }
            return pem == null || pem.isBlank() ? Optional.empty() : Optional.of(pem);
        }

        /** 内存模式注册新用户时补充动态公钥。 */
        void register(String userId, String pem) {
            if (userId != null && pem != null && !pem.isBlank()) {
                dynamic.put(userId, pem.trim());
            }
        }
    }

    /**
     * JDBC 版用户公钥仓库。
     *
     * <p>从 KDC 用户凭据表读取已启用账号的 rsa_public_key_pem。</p>
     */
    final class JdbcUserPublicKeyRepository implements UserPublicKeyRepository {
        private final JdbcSupport jdbc;

        JdbcUserPublicKeyRepository(JdbcSupport jdbc) {
            this.jdbc = jdbc;
        }

        /** 查询启用状态账号的 RSA 公钥。 */
        @Override
        public Optional<String> findPublicKeyPem(String userId) {
            String sql = "SELECT rsa_public_key_pem FROM kdc_user_credentials WHERE user_id = ? AND account_status = 1";
            try (Connection c = jdbc.open();
                 PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    String pem = rs.getString("rsa_public_key_pem");
                    return pem == null || pem.isBlank() ? Optional.empty() : Optional.of(pem.trim());
                }
            } catch (Exception e) {
                System.err.println("[Lib-DB] user public key lookup failed: " + e.getMessage());
                return Optional.empty();
            }
        }
    }
}
