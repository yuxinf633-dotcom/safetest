package com.netclass.library.kdc.directory;

import java.util.Optional;

final class InMemoryKdcDirectoryAdapter implements KdcDirectory {

    @Override
    public Optional<KdcUserRecord> findUser(String userId) {
        return InMemoryKdcDirectory.findUser(userId);
    }
}
