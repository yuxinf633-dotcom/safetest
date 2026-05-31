package com.netclass.library.server.audit;

import com.netclass.library.common.dto.AuditSignatureRecord;
import com.netclass.library.server.db.JdbcSupport;
import com.netclass.library.server.security.NonRepudiationService;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

/**
 * MySQL 版审计仓库。
 *
 * <p>负责把 AP 操作结果写入 lib_audit_log，并在管理员查看日志时复核 RSA 签名。</p>
 */
final class JdbcAuditRepository implements AuditRepository {

    private final JdbcSupport jdbc;

    JdbcAuditRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    /** 把一次业务操作和双方签名证据写入 lib_audit_log。 */
    @Override
    public void append(
            String userId,
            int actionCode,
            int statusCode,
            String networkType,
            Integer resourceId,
            String detail,
            AuditSignatureRecord signatures
    ) {
        AuditSignatureRecord sig = signatures == null ? AuditSignatureRecord.unsigned() : signatures;
        String sql = "INSERT INTO lib_audit_log (user_id, action_code, status_code, network_type, resource_id, detail, "
                + "client_signature, server_signature, client_canonical, server_canonical, client_sig_verified, server_sig_verified) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.setInt(2, actionCode);
            ps.setInt(3, statusCode);
            ps.setString(4, networkType);
            if (resourceId == null) {
                ps.setNull(5, java.sql.Types.INTEGER);
            } else {
                ps.setInt(5, resourceId);
            }
            ps.setString(6, detail == null ? "" : detail.substring(0, Math.min(1000, detail.length())));
            ps.setString(7, sig.clientSignature());
            ps.setString(8, sig.serverSignature());
            ps.setString(9, truncate(sig.clientCanonical(), 2000));
            ps.setString(10, truncate(sig.serverCanonical(), 2000));
            ps.setInt(11, sig.clientVerified() ? 1 : 0);
            ps.setInt(12, sig.serverVerified() ? 1 : 0);
            ps.executeUpdate();
        } catch (Exception e) {
            System.err.println("[Lib-DB] audit append: " + e.getMessage());
        }
    }

    /** 查询最近的审计日志，直接使用入库时保存的验签标记。 */
    @Override
    public List<String> recent(int limit) {
        List<String> out = new ArrayList<>();
        String sql = "SELECT log_id, user_id, action_code, status_code, network_type, resource_id, detail, created_at, "
                + "client_signature, server_signature, client_sig_verified, server_sig_verified "
                + "FROM lib_audit_log ORDER BY log_id DESC LIMIT ?";
        try (Connection c = jdbc.open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(formatRow(rs));
                }
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] audit recent: " + e.getMessage());
        }
        return out;
    }

    /** 查询最近的审计日志，并现场重新验 RSA 签名。 */
    @Override
    public List<String> recentWithVerification(int limit, NonRepudiationService nonRepudiation) {
        List<String> out = new ArrayList<>();
        String sql = "SELECT log_id, user_id, action_code, status_code, network_type, detail, created_at, "
                + "client_signature, server_signature, client_canonical, server_canonical "
                + "FROM lib_audit_log ORDER BY log_id DESC LIMIT ?";
        try (Connection c = jdbc.open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(formatVerifiedRow(rs, nonRepudiation));
                }
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] audit recentWithVerification: " + e.getMessage());
        }
        return out;
    }

    /** 把数据库一行审计记录格式化，并现场显示客户端/服务端签名复核结果。 */
    private static String formatVerifiedRow(ResultSet rs, NonRepudiationService nr) throws java.sql.SQLException {
        String userId = rs.getString("user_id");
        String clientSig = rs.getString("client_signature");
        String serverSig = rs.getString("server_signature");
        String clientCanonical = rs.getString("client_canonical");
        String serverCanonical = rs.getString("server_canonical");

        boolean clientOk = hasText(clientSig) && hasText(clientCanonical)
                && nr.verifyStoredClientSignature(userId, clientCanonical, clientSig);
        boolean serverOk = hasText(serverSig) && hasText(serverCanonical)
                && nr.verifyStoredServerSignature(serverCanonical, serverSig);

        String sigTag = " [客户端签=" + (clientOk ? "验签通过" : "验签失败")
                + " 服务端签=" + (serverOk ? "验签通过" : "验签失败") + "]";
        return rs.getTimestamp("created_at") + sigTag + " user=" + userId
                + " action=" + rs.getInt("action_code")
                + " status=" + rs.getInt("status_code")
                + " net=" + rs.getString("network_type")
                + " " + rs.getString("detail");
    }

    /** 把数据库一行审计记录格式化，使用入库时保存的验签状态。 */
    static String formatRow(ResultSet rs) throws java.sql.SQLException {
        String sigTag = signatureTag(
                rs.getInt("client_sig_verified"),
                rs.getInt("server_sig_verified"),
                rs.getString("client_signature"),
                rs.getString("server_signature")
        );
        return rs.getTimestamp("created_at") + sigTag + " user=" + rs.getString("user_id")
                + " action=" + rs.getInt("action_code")
                + " status=" + rs.getInt("status_code")
                + " net=" + rs.getString("network_type")
                + " " + rs.getString("detail");
    }

    /** 生成审计行前面的签名状态标签。 */
    private static String signatureTag(int clientVerified, int serverVerified, String clientSig, String serverSig) {
        if (!hasText(clientSig) && !hasText(serverSig)) {
            return " [无签名]";
        }
        return " [客户端签=" + (clientVerified == 1 ? "已验" : "未验")
                + " 服务端签=" + (serverVerified == 1 ? "已验" : "未验") + "]";
    }

    /** 判断字符串是否非空。 */
    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** 限制入库签名原文长度，避免审计详情字段过大。 */
    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
