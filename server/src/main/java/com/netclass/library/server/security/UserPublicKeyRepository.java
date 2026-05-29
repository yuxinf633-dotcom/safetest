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

public interface UserPublicKeyRepository {

    // 根据用户 ID 查询其登记的 RSA 公钥 PEM
    Optional<String> findPublicKeyPem(String userId);

    // 有数据库配置时读数据库；否则使用内存种子公钥，方便本地演示
    static UserPublicKeyRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcUserPublicKeyRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryUserPublicKeyRepository();
    }

    final class InMemoryUserPublicKeyRepository implements UserPublicKeyRepository {
        // 演示账号的预置公钥，和客户端资源目录中的私钥配对
        private static final Map<String, String> KEYS = Map.of(
                "20260001", RsaKeyResources.readClasspathPem("rsa-seed/20260001-public.pem"),
                "20260002", RsaKeyResources.readClasspathPem("rsa-seed/20260002-public.pem"),
                "ADMIN_01", RsaKeyResources.readClasspathPem("rsa-seed/ADMIN_01-public.pem")
        );
        // 运行期注册的新用户公钥，仅在内存模式下保存
        private final Map<String, String> dynamic = new ConcurrentHashMap<>();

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

        // 内存模式下注册用户时可调用，补充动态公钥
        void register(String userId, String pem) {
            if (userId != null && pem != null && !pem.isBlank()) {
                dynamic.put(userId, pem.trim());
            }
        }
    }

    final class JdbcUserPublicKeyRepository implements UserPublicKeyRepository {
        private final JdbcSupport jdbc;

        // JDBC 模式从 KDC 用户凭据表读取已启用账号的公钥
        JdbcUserPublicKeyRepository(JdbcSupport jdbc) {
            this.jdbc = jdbc;
        }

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
