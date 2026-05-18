package com.netclass.library.server.resource;

public final class ResourceEntity {

    private final int resourceId;
    private final String resourceName;
    private final int requiredLevel;
    private final int actionCode;
    private final String summaryText;
    private final String storagePath;

    public ResourceEntity(int resourceId, String resourceName, int requiredLevel, int actionCode, String summaryText) {
        this(resourceId, resourceName, requiredLevel, actionCode, summaryText, null);
    }

    public ResourceEntity(
            int resourceId,
            String resourceName,
            int requiredLevel,
            int actionCode,
            String summaryText,
            String storagePath
    ) {
        this.resourceId = resourceId;
        this.resourceName = resourceName;
        this.requiredLevel = requiredLevel;
        this.actionCode = actionCode;
        this.summaryText = summaryText;
        this.storagePath = storagePath;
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

    /** Query response text. */
    public String data() {
        return summaryText;
    }

    public String summaryText() {
        return summaryText;
    }

    public String storagePath() {
        return storagePath;
    }
}
