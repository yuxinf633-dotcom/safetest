package com.netclass.library.server.reservation;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

import java.util.List;
import java.util.Optional;

public interface ReservationRepository {

    long create(String userId, int bookId);

    Optional<ReservationEntity> findById(long reservationId);

    List<String> listWaitingSummary();

    List<String> listWaitingSummary(Integer bookId);

    boolean allocate(long reservationId, String librarianId);

    static ReservationRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcReservationRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryReservationRepository();
    }
}
