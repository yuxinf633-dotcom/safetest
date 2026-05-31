package com.netclass.library.server.resource;

/**
 * 电子资源目录实体，对应 lib_resource_catalog。
 *
 * <p>它描述的是“可访问资源”，不一定等同于一本实体书：可能是电子书、内部资料或涉密文档。</p>
 */
public final class ResourceEntity {

    private final int resourceId;
    private final String resourceName;
    private final int requiredLevel;
    private final int actionCode;
    private final String summaryText;
    private final String storagePath;

    /** 创建没有下载文件路径的资源。 */
    public ResourceEntity(int resourceId, String resourceName, int requiredLevel, int actionCode, String summaryText) {
        this(resourceId, resourceName, requiredLevel, actionCode, summaryText, null);
    }

    /** 创建完整资源对象。 */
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

    /** 资源 ID。 */
    public int resourceId() {
        return resourceId;
    }

    /** 资源名称。 */
    public String resourceName() {
        return resourceName;
    }

    /** 访问所需等级：1 公开，2 内部，3 涉密。 */
    public int requiredLevel() {
        return requiredLevel;
    }

    /** 资源默认支持的业务动作，例如查询或下载。 */
    public int actionCode() {
        return actionCode;
    }

    /** 查询响应时展示的摘要文本。 */
    public String data() {
        return summaryText;
    }

    public String summaryText() {
        return summaryText;
    }

    /** classpath 中保存电子资源正文的路径。 */
    public String storagePath() {
        return storagePath;
    }
}
