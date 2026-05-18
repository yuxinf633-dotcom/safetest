package com.netclass.library.server.book;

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
    public boolean onShelf() {
        return shelfStatus == 1;
    }
}
