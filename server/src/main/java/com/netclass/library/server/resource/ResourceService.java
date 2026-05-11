package com.netclass.library.server.resource;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ResourceService {

    private final Map<Integer, ResourceEntity> resources = new LinkedHashMap<>();

    public ResourceService() {
        resources.put(1001, new ResourceEntity(
                1001,
                "高等数学（公开版）",
                1,
                1,
                "公开资源：高等数学目录、教材简介、借阅说明。"));
        resources.put(2001, new ResourceEntity(
                2001,
                "实验室保密手册",
                2,
                2,
                "内部资源：实验室安全规范、设备使用说明、研究资料下载入口。"));
        resources.put(3001, new ResourceEntity(
                3001,
                "校史机密档案 1952",
                3,
                2,
                "机密资源：校史馆藏档案摘要，仅允许馆长在内网环境访问。"));
    }

    public ResourceEntity findById(int resourceId) {
        return resources.get(resourceId);
    }

    public ResourceEntity findByHint(String hint, Integer levelFilter) {
        String normalized = hint == null ? "" : hint.trim().toLowerCase();
        for (ResourceEntity resource : resources.values()) {
            if (levelFilter != null && resource.requiredLevel() != levelFilter) {
                continue;
            }
            if (normalized.isEmpty()
                    || resource.resourceName().toLowerCase().contains(normalized)
                    || String.valueOf(resource.resourceId()).contains(normalized)) {
                return resource;
            }
        }
        return null;
    }

    public Collection<ResourceEntity> listAll() {
        return resources.values();
    }
}
