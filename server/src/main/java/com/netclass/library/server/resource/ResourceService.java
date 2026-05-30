package com.netclass.library.server.resource;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 内存资源服务。
 *
 * <p>这是早期/本地模式下的资源目录，提供公开资源、内部资源、涉密资源三种等级的演示数据。</p>
 */
public final class ResourceService {

    private final Map<Integer, ResourceEntity> resources = new LinkedHashMap<>();

    /** 初始化内存资源目录。 */
    public ResourceService() {
        resources.put(1001, new ResourceEntity(
                1001,
                "High Mathematics (public edition)",
                1,
                1,
                "公开资源：高等数学目录、教材简介、借阅说明。",
                "library-data/math_v7.txt"));
        resources.put(2001, new ResourceEntity(
                2001,
                "Laboratory Confidential Manual",
                2,
                2,
                "内部资源：实验室安全规范、设备使用说明、研究资料摘要。",
                "library-data/lab_manual.txt"));
        resources.put(3001, new ResourceEntity(
                3001,
                "Classified School History Archive 1952",
                3,
                2,
                "涉密资源：校史馆藏档案摘要，仅允许管理员在内网环境访问。",
                "library-data/history_1952.txt"));
    }

    /** 按资源 ID 查询资源。 */
    public ResourceEntity findById(int resourceId) {
        return resources.get(resourceId);
    }

    /** 按关键词和可选等级筛选资源，返回第一条匹配结果。 */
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

    /** 返回全部内存资源。 */
    public Collection<ResourceEntity> listAll() {
        return resources.values();
    }
}
