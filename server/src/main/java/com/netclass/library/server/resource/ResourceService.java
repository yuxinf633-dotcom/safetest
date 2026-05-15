package com.netclass.library.server.resource;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ResourceService {

    private final Map<Integer, ResourceEntity> resources = new LinkedHashMap<>();

    public ResourceService() {
        resources.put(1001, new ResourceEntity(
                1001,
                "High Mathematics (public edition)",
                1,
                1,
                "Public resource: catalog, textbook introduction, and borrowing notes."));

        // actionCode is the AP action allowed by the resource. The current client sends action=1 for query.
        resources.put(2001, new ResourceEntity(
                2001,
                "Laboratory Confidential Manual",
                2,
                1,
                "Internal resource: lab safety rules, device usage notes, and research material summary."));

        resources.put(3001, new ResourceEntity(
                3001,
                "Classified School History Archive 1952",
                3,
                1,
                "Classified resource: archive summary, accessible only by Level 3 users on the internal network."));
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
