package com.netclass.library.server.resource;

/**
 * 内存版资源仓库。
 *
 * <p>底层复用 ResourceService 的种子资源，主要用于没有数据库时的本地演示。</p>
 */
final class InMemoryResourceRepository implements ResourceRepository {

    private final ResourceService delegate = new ResourceService();

    /** 按资源 ID 查询内存资源。 */
    @Override
    public ResourceEntity findById(int resourceId) {
        return delegate.findById(resourceId);
    }

    /** 按提示词和等级筛选内存资源。 */
    @Override
    public ResourceEntity findByHint(String hint, Integer levelFilter) {
        return delegate.findByHint(hint, levelFilter);
    }
}
