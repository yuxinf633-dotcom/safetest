package com.netclass.library.server.book;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

import java.util.List;
import java.util.Optional;

public interface BookRepository {

    Optional<BookEntity> findById(int bookId);

    List<BookEntity> search(String keyword, Integer levelFilter);

    List<BookEntity> listAll();

    boolean updateShelf(int bookId, int shelfStatus, int availableDelta);

    static BookRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcBookRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryBookRepository();
    }
}
