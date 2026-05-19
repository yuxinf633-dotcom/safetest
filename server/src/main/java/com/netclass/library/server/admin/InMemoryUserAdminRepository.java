package com.netclass.library.server.admin;

import com.netclass.library.server.security.InMemoryRevocationRepository;

import java.util.List;

final class InMemoryUserAdminRepository implements UserAdminRepository {

    @Override
    public List<String> listUsers() {
        return List.of(
                "20260001 L1 READER 张三 [正常]",
                "20260002 L2 LIBRARIAN 李馆员 [正常]",
                "ADMIN_01 L3 ADMIN 系统管理员 [正常]"
        );
    }

    @Override
    public boolean setAccountStatus(String userId, int status) {
        return userId != null && !userId.isBlank();
    }

    @Override
    public boolean setUserLevel(String userId, int userLevel) {
        return userId != null && userLevel >= 1 && userLevel <= 3;
    }

    @Override
    public boolean revokeTickets(String userId, String adminId, String reason) {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        InMemoryRevocationRepository.instance().revoke(userId);
        return true;
    }

    @Override
    public boolean clearTicketRevocation(String userId) {
        if (userId == null) {
            return false;
        }
        InMemoryRevocationRepository.instance().clear(userId);
        return true;
    }
}
