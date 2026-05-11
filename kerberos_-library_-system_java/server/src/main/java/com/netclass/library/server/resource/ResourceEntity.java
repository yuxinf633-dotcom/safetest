package com.netclass.library.server.resource;

public final class ResourceEntity {

    private final int resourceId;
    private final String resourceName;
    private final int requiredLevel;
    private final int actionCode;
    private final String data;

    public ResourceEntity(int resourceId, String resourceName, int requiredLevel, int actionCode, String data) {
        this.resourceId = resourceId;
        this.resourceName = resourceName;
        this.requiredLevel = requiredLevel;
        this.actionCode = actionCode;
        this.data = data;
    }

    public int resourceId() {
        return resourceId;
    }

    public String resourceName() {
        return resourceName;
    }

    public int requiredLevel() {
        return requiredLevel;
    }

    public int actionCode() {
        return actionCode;
    }

    public String data() {
        return data;
    }
}
