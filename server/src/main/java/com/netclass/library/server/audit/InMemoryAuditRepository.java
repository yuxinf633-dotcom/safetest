package com.netclass.library.server.audit;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

final class InMemoryAuditRepository implements AuditRepository {

    private final Deque<String> lines = new ConcurrentLinkedDeque<>();

    @Override
    public void append(String userId, int actionCode, int statusCode, String networkType, Integer resourceId, String detail) {
        lines.addFirst(LocalDateTime.now() + " user=" + userId + " action=" + actionCode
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
}
