package com.netclass.library.common.dto;

import java.util.List;
import java.util.Map;

/**
 * BusinessResultPayload - AP 响应中的结构化业务结果（列表/属性等，供 UI 展示）
 */
public record BusinessResultPayload(
        String kind,
        String title,
        List<String> lines,
        Map<String, String> attributes
) {
    public static BusinessResultPayload empty(String kind, String title) {
        return new BusinessResultPayload(kind, title, List.of(), Map.of());
    }

    public static BusinessResultPayload lines(String kind, String title, List<String> lines) {
        return new BusinessResultPayload(kind, title, lines == null ? List.of() : List.copyOf(lines), Map.of());
    }

    public static BusinessResultPayload attributes(String kind, String title, Map<String, String> attributes) {
        return new BusinessResultPayload(kind, title, List.of(), attributes == null ? Map.of() : Map.copyOf(attributes));
    }

    public static BusinessResultPayload of(
            String kind,
            String title,
            List<String> lines,
            Map<String, String> attributes
    ) {
        return new BusinessResultPayload(
                kind,
                title,
                lines == null ? List.of() : List.copyOf(lines),
                attributes == null ? Map.of() : Map.copyOf(attributes)
        );
    }
}
