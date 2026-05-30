package com.netclass.library.server.audit;

import com.netclass.library.common.dto.AuditSignatureRecord;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

import java.util.List;

/**
 * 审计日志仓库接口。
 *
 * <p>业务层不关心日志最终写 MySQL 还是写内存，只调用这个接口追加和查询审计记录。</p>
 */
public interface AuditRepository {

    /** 追加一条审计记录，包含用户、动作、状态、网络类型、资源 ID 和双方签名证据。 */
    void append(
            String userId,
            int actionCode,
            int statusCode,
            String networkType,
            Integer resourceId,
            String detail,
            AuditSignatureRecord signatures
    );

    /** 查询最近的审计日志，不额外重新验签。 */
    List<String> recent(int limit);

    /** 查询最近的审计日志，并用 RSA 公钥重新验证客户端签名和服务端签名。 */
    List<String> recentWithVerification(int limit, com.netclass.library.server.security.NonRepudiationService nonRepudiation);

    /** 根据配置选择 JDBC 实现或内存实现。没有 jdbc.url 时自动退回内存模式。 */
    static AuditRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcAuditRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryAuditRepository();
    }
}
