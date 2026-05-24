package com.netclass.library.server.book;

import com.netclass.library.server.db.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class JdbcBookRepository implements BookRepository {

    private final JdbcSupport jdbc;

    JdbcBookRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<BookEntity> findById(int bookId) {
        String sql = "SELECT book_id, isbn, title, author, category, location, total_count, available_count, "
                + "security_level, ebook_type, catalog_res_id, shelf_status FROM lib_book WHERE book_id = ?";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, bookId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(map(rs));
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] book findById: " + e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public List<BookEntity> search(String keyword, Integer levelFilter) {
        List<BookEntity> out = new ArrayList<>();
        String sql = "SELECT book_id, isbn, title, author, category, location, total_count, available_count, "
                + "security_level, ebook_type, catalog_res_id, shelf_status FROM lib_book WHERE shelf_status = 1";
        try (Connection c = jdbc.open();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            String k = keyword == null ? "" : keyword.trim().toLowerCase();
            while (rs.next()) {
                BookEntity b = map(rs);
                if (levelFilter != null && b.securityLevel() != levelFilter) {
                    continue;
                }
                if (!k.isEmpty()) {
                    if (!b.title().toLowerCase().contains(k)
                            && !String.valueOf(b.bookId()).contains(k)
                            && (b.author() == null || !b.author().toLowerCase().contains(k))) {
                        continue;
                    }
                }
                out.add(b);
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] book search: " + e.getMessage());
        }
        return out;
    }

    @Override
    public List<BookEntity> listAll() {
        List<BookEntity> out = new ArrayList<>();
        String sql = "SELECT book_id, isbn, title, author, category, location, total_count, available_count, "
                + "security_level, ebook_type, catalog_res_id, shelf_status FROM lib_book ORDER BY book_id";
        try (Connection c = jdbc.open();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(map(rs));
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] book listAll: " + e.getMessage());
        }
        return out;
    }

    @Override
    public boolean updateShelf(int bookId, int shelfStatus, int availableDelta) {
        String sql = "UPDATE lib_book SET shelf_status = ?, available_count = GREATEST(0, available_count + ?) "
                + "WHERE book_id = ?";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, shelfStatus);
            ps.setInt(2, availableDelta);
            ps.setInt(3, bookId);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            System.err.println("[Lib-DB] book updateShelf: " + e.getMessage());
            return false;
        }
    }

    private static BookEntity map(ResultSet rs) throws Exception {
        int catalogRes = rs.getObject("catalog_res_id") == null ? -1 : rs.getInt("catalog_res_id");
        return new BookEntity(
                rs.getInt("book_id"),
                rs.getString("isbn"),
                rs.getString("title"),
                rs.getString("author"),
                rs.getString("category"),
                rs.getString("location"),
                rs.getInt("total_count"),
                rs.getInt("available_count"),
                rs.getInt("security_level"),
                rs.getString("ebook_type"),
                catalogRes > 0 ? catalogRes : null,
                rs.getInt("shelf_status")
        );
    }
}
