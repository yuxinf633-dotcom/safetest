package com.netclass.library.server.book;

/**
 * 图书主表 lib_book 对应的领域对象。
 *
 * <p>包含图书 ID、书名、作者、库存、密级、电子资源类型和上下架状态。</p>
 */
public record BookEntity(
        int bookId,
        String isbn,
        String title,
        String author,
        String category,
        String location,
        int totalCount,
        int availableCount,
        int securityLevel,
        String ebookType,
        Integer catalogResId,
        int shelfStatus
) {
    /** 判断图书是否处于“在架”状态，1 表示在架，0 表示下架。 */
    public boolean onShelf() {
        return shelfStatus == 1;
    }
}
