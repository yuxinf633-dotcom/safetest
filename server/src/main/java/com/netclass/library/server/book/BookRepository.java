package com.netclass.library.server.book;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

import java.util.List;
import java.util.Optional;

/**
 * 图书仓库接口。
 *
 * <p>业务层通过它读写图书数据，不直接关心底层是 MySQL 还是内存种子数据。</p>
 */
public interface BookRepository {

    /** 按图书 ID 查询一本书。 */
    Optional<BookEntity> findById(int bookId);

    /** 按关键词和可选密级筛选图书。 */
    List<BookEntity> search(String keyword, Integer levelFilter);

    /** 列出全部图书，馆员上下架管理会用到。 */
    List<BookEntity> listAll();

    /** 更新上下架状态，并按 delta 调整可借库存。 */
    boolean updateShelf(int bookId, int shelfStatus, int availableDelta);

    /** 根据配置创建 JDBC 或内存版仓库。 */
    static BookRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcBookRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryBookRepository();
    }
}
