package com.warehouse.slotting.service;

import com.warehouse.slotting.dto.auth.AdminUserResponse;
import com.warehouse.slotting.entity.User;
import com.warehouse.slotting.entity.UserRole;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static com.warehouse.slotting.exception.UseCaseException.Kind.*;

@Service
public class UserAdministrationService {
    private final UserRepository users;
    private final PasswordEncoder passwords;

    public UserAdministrationService(UserRepository users, PasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    @Transactional(readOnly = true)
    public List<AdminUserResponse> list() {
        return users.findAll(Sort.by("login", "id")).stream().map(AdminUserResponse::from).toList();
    }

    @Transactional
    public AdminUserResponse create(long actorId, String login, String fullName, String password, UserRole role) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new UseCaseException(INVALID_INPUT, "Password exceeds 72 UTF-8 bytes");
        }

        // Hash before locking so other administration requests can continue during BCrypt.
        String hash = passwords.encode(password);
        requireActiveAdmin(actorId);
        try {
            return AdminUserResponse.from(users.saveAndFlush(new User(login.strip(), fullName.strip(), hash, role)));
        } catch (DataIntegrityViolationException ex) {
            if (ex.getMostSpecificCause() instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                throw new UseCaseException(CONFLICT, "Login already exists");
            }
            throw ex;
        }
    }

    @Transactional
    public AdminUserResponse assignRole(long actorId, long userId, UserRole role) {
        requireActiveAdmin(actorId);
        if (actorId == userId && role != UserRole.admin) {
            throw new UseCaseException(CONFLICT, "You cannot change your own administrator role");
        }
        User user = findUser(userId);
        user.setRole(role);
        return AdminUserResponse.from(user);
    }

    @Transactional
    public AdminUserResponse deactivate(long actorId, long userId) {
        requireActiveAdmin(actorId);
        if (actorId == userId) {
            throw new UseCaseException(CONFLICT, "You cannot deactivate your own account");
        }
        User user = findUser(userId);
        user.setActive(false);
        return AdminUserResponse.from(user);
    }

    private User findUser(long userId) {
        return users.findById(userId)
                .orElseThrow(() -> new UseCaseException(NOT_FOUND, "User not found"));
    }

    private void requireActiveAdmin(long actorId) {
        // Serialize account writes and recheck the caller after acquiring the locks.
        var admins = users.lockActiveUsersWithRole(UserRole.admin);
        if (admins.stream().noneMatch(user -> Objects.equals(user.getId(), actorId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access required");
        }
    }
}
