package com.netclass.library.server.audit;

import com.netclass.library.common.dto.AuditSignatureRecord;
import com.netclass.library.server.security.NonRepudiationService;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

final class InMemoryAuditRepository implements AuditRepository {

    private final Deque<String> lines = new ConcurrentLinkedDeque<>();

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

    @Override
    public List<String> recentWithVerification(int limit, NonRepudiationService nonRepudiation) {
        return recent(limit);
    }
}
