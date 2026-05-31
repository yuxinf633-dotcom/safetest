package com.netclass.library.server.book;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存版图书仓库。
 *
 * <p>没有配置数据库时使用，内置几本种子图书，方便本地直接演示查询、密级和上下架逻辑。</p>
 */
final class InMemoryBookRepository implements BookRepository {

    private final Map<Integer, BookEntity> books = new ConcurrentHashMap<>();

    InMemoryBookRepository() {
        put(new BookEntity(1001, "9787040396614", "高等数学(第七版)", "同济大学", "理工",
                "A区1架", 10, 8, 1, "EBOOK_PUBLIC", 1001, 1));
        put(new BookEntity(1002, "9787121411748", "计算机网络 第8版", "谢希仁", "理工",
                "A区2架", 5, 3, 1, "PHYSICAL", null, 1));
        put(new BookEntity(2001, null, "实验室保密手册", "实验中心", "内部",
                "B区保密柜", 3, 2, 2, "EBOOK_INTERNAL", 2001, 1));
        put(new BookEntity(3001, null, "校史绝密档案1952", "校史馆", "珍藏",
                "C区绝密库", 1, 1, 3, "EBOOK_INTERNAL", 3001, 1));
    }

    /** 把种子图书放入内存表。 */
    private void put(BookEntity b) {
        books.put(b.bookId(), b);
    }

    @Override
    public Optional<BookEntity> findById(int bookId) {
        return Optional.ofNullable(books.get(bookId));
    }

    @Override
    public List<BookEntity> listAll() {
        return books.values().stream()
                .sorted((a, b) -> Integer.compare(a.bookId(), b.bookId()))
                .toList();
    }

    @Override
    public List<BookEntity> search(String keyword, Integer levelFilter) {
        List<BookEntity> out = new ArrayList<>();
        String k = keyword == null ? "" : keyword.trim().toLowerCase();
        for (BookEntity b : books.values()) {
            if (b.shelfStatus() != 1) {
                continue;
            }
            if (levelFilter != null && b.securityLevel() != levelFilter) {
                continue;
            }
            if (!k.isEmpty() && !b.title().toLowerCase().contains(k) && !String.valueOf(b.bookId()).contains(k)) {
                continue;
            }
            out.add(b);
        }
        return out;
    }

    @Override
    public boolean updateShelf(int bookId, int shelfStatus, int availableDelta) {
        BookEntity old = books.get(bookId);
        if (old == null) {
            return false;
        }
        int available = Math.max(0, old.availableCount() + availableDelta);
        books.put(bookId, new BookEntity(
                old.bookId(), old.isbn(), old.title(), old.author(), old.category(), old.location(),
                old.totalCount(), available, old.securityLevel(), old.ebookType(), old.catalogResId(), shelfStatus
        ));
        return true;
    }
}
