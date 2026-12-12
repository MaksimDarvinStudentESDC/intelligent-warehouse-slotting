package com.warehouse.slotting.dto.auth;

import com.warehouse.slotting.entity.User;
import com.warehouse.slotting.entity.UserRole;

public record AdminUserResponse(Long id, String login, String fullName, UserRole role, boolean active) {
    public static AdminUserResponse from(User user) {
        return new AdminUserResponse(user.getId(), user.getLogin(), user.getFullName(),
                user.getRole(), user.isActive());
    }
}
