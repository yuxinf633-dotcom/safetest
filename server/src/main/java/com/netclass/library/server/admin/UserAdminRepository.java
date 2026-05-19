package com.netclass.library.server.admin;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

import java.util.List;

public interface UserAdminRepository {

    List<String> listUsers();

    boolean setAccountStatus(String userId, int status);

    boolean setUserLevel(String userId, int userLevel);

    boolean revokeTickets(String userId, String adminId, String reason);

    boolean clearTicketRevocation(String userId);

    static UserAdminRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcUserAdminRepository(new JdbcSupport(settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryUserAdminRepository();
    }
}
