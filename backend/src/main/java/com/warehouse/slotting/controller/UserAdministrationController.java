package com.warehouse.slotting.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.warehouse.slotting.dto.auth.AdminUserResponse;
import com.warehouse.slotting.entity.UserRole;
import com.warehouse.slotting.service.UserAdministrationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/users")
public class UserAdministrationController {
    private final UserAdministrationService users;

    public UserAdministrationController(UserAdministrationService users) {
        this.users = users;
    }

    public record CreateUserRequest(
            @NotBlank @Size(max = 64) String login,
            @NotBlank @Size(max = 128) String fullName,
            @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotNull UserRole role
    ) {
        @Override
        public String toString() {
            return "CreateUserRequest[login=" + login + ", role=" + role + "]";
        }
    }

    public record AssignRoleRequest(@NotNull UserRole role) {}

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalidRequest() {
        return Map.of("message", "Check the account fields. The password must have at least 8 characters.");
    }

    @GetMapping
    public List<AdminUserResponse> list() {
        return users.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminUserResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateUserRequest request) {
        return users.create(Long.parseLong(jwt.getSubject()), request.login(), request.fullName(),
                request.password(), request.role());
    }

    @PutMapping("/{id}/role")
    public AdminUserResponse assignRole(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                        @Valid @RequestBody AssignRoleRequest request) {
        return users.assignRole(Long.parseLong(jwt.getSubject()), id, request.role());
    }

    @PostMapping("/{id}/deactivate")
    public AdminUserResponse deactivate(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return users.deactivate(Long.parseLong(jwt.getSubject()), id);
    }
}
