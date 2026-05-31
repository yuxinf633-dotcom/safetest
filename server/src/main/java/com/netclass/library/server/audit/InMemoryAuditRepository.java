package com.netclass.library.server.audit;

import com.netclass.library.common.dto.AuditSignatureRecord;
import com.netclass.library.server.security.NonRepudiationService;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * 内存版审计仓库。
 *
 * <p>没有配置数据库时使用，适合本地演示和单元测试；服务重启后数据会丢失。</p>
 */
final class InMemoryAuditRepository implements AuditRepository {

    private final Deque<String> lines = new ConcurrentLinkedDeque<>();

    /** 追加一条内存审计记录，最多保留最近 200 条。 */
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
        String sigTag = (sig.clientSignature() == null && sig.serverSignature() == null)
                ? " [无签名]"
                : " [客户端签=" + (sig.clientVerified() ? "已验" : "未验")
                + " 服务端签=" + (sig.serverVerified() ? "已验" : "未验") + "]";
        lines.addFirst(LocalDateTime.now() + sigTag + " user=" + userId + " action=" + actionCode
                + " status=" + statusCode + " net=" + networkType + " " + detail);
        while (lines.size() > 200) {
            lines.removeLast();
        }
    }

    /** 返回最近 limit 条内存审计记录。 */
    @Override
    public List<String> recent(int limit) {
        List<String> out = new ArrayList<>();
        int n = 0;
        for (String line : lines) {
            out.add(line);
            if (++n >= limit) {
                break;
            }
        }
        return out;
    }

    /** 内存模式没有完整签名原文落库，直接返回当前内存记录。 */
    @Override
    public List<String> recentWithVerification(int limit, NonRepudiationService nonRepudiation) {
        return recent(limit);
    }
}
