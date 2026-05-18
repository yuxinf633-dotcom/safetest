package com.netclass.library.server.resource;

final class InMemoryResourceRepository implements ResourceRepository {

    private final ResourceService delegate = new ResourceService();

    @Override
    public ResourceEntity findById(int resourceId) {
        return delegate.findById(resourceId);
    }

    @Override
    public ResourceEntity findByHint(String hint, Integer levelFilter) {
        return delegate.findByHint(hint, levelFilter);
    }
}
