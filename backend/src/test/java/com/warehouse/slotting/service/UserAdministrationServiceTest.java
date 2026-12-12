package com.warehouse.slotting.service;

import com.warehouse.slotting.entity.User;
import com.warehouse.slotting.entity.UserRole;
import com.warehouse.slotting.exception.UseCaseException;
import com.warehouse.slotting.repository.UserRepository;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserAdministrationServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final UserAdministrationService service = new UserAdministrationService(users, passwords);
    private final User admin = user(1L, UserRole.admin);
    private final User operator = user(2L, UserRole.operator);

    @Test
    void listsAccountsWithoutPasswordHashes() {
        when(users.findAll(Sort.by("login", "id"))).thenReturn(List.of(admin, operator));
        var result = service.list();
        assertEquals(List.of(1L, 2L), result.stream().map(account -> account.id()).toList());
        assertEquals(UserRole.operator, result.getLast().role());
        assertTrue(result.getLast().active());
    }

    @Test
    void createsAccountWithTrimmedNamesAndEncodedPassword() {
        allowAdmin();
        when(passwords.encode("temp-password")).thenReturn("hash");
        when(users.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            assertEquals("hash", saved.getPasswordHash());
            return saved;
        });

        var result = service.create(1L, "  picker  ", "  Test Picker  ", "temp-password", UserRole.operator);
        assertEquals("picker", result.login());
        assertEquals("Test Picker", result.fullName());
        assertEquals(UserRole.operator, result.role());
        assertTrue(result.active());
    }

    @Test
    void rejectsPasswordBeyondBcryptByteLimit() {
        var error = assertThrows(UseCaseException.class,
                () -> service.create(1L, "picker", "Picker", "é".repeat(37), UserRole.operator));
        assertEquals(UseCaseException.Kind.INVALID_INPUT, error.kind());
        verifyNoInteractions(users, passwords);
    }

    @Test
    void reportsDuplicateLogin() {
        allowAdmin();
        when(users.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException(
                "duplicate", new SQLException("unique login", "23505")));

        var error = assertThrows(UseCaseException.class,
                () -> service.create(1L, "picker", "Picker", "temp-password", UserRole.operator));
        assertEquals(UseCaseException.Kind.CONFLICT, error.kind());
    }

    @Test
    void allowsAdminToChangeRoleAndDeactivateAnotherAccount() {
        allowAdmin();
        when(users.findById(2L)).thenReturn(Optional.of(operator));

        assertEquals(UserRole.planner, service.assignRole(1L, 2L, UserRole.planner).role());
        assertFalse(service.deactivate(1L, 2L).active());
        assertFalse(operator.isActive());
    }

    @Test
    void preventsAdminFromRemovingOwnAccess() {
        allowAdmin();

        assertEquals(UseCaseException.Kind.CONFLICT, assertThrows(UseCaseException.class,
                () -> service.assignRole(1L, 1L, UserRole.operator)).kind());
        assertEquals(UseCaseException.Kind.CONFLICT, assertThrows(UseCaseException.class,
                () -> service.deactivate(1L, 1L)).kind());
        verify(users, never()).findById(anyLong());
    }

    @Test
    void rejectsWritesWhenActorIsNoLongerAnActiveAdmin() {
        allowAdmin();
        var error = assertThrows(ResponseStatusException.class, () -> service.deactivate(2L, 1L));
        assertEquals(403, error.getStatusCode().value());
        verify(users, never()).findById(anyLong());
    }

    @Test
    void reportsMissingTargetAccount() {
        allowAdmin();
        assertEquals(UseCaseException.Kind.NOT_FOUND, assertThrows(UseCaseException.class,
                () -> service.deactivate(1L, 99L)).kind());
    }

    private void allowAdmin() {
        when(users.lockActiveUsersWithRole(UserRole.admin)).thenReturn(List.of(admin));
    }

    private static User user(long id, UserRole role) {
        var user = new User(role.name(), role.name(), "hash", role);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
