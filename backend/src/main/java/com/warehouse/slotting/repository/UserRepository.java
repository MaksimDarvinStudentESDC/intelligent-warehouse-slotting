package com.warehouse.slotting.repository;

import com.warehouse.slotting.entity.User;
import com.warehouse.slotting.entity.UserRole;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.role = :role and u.active = true order by u.id")
    List<User> lockActiveUsersWithRole(@Param("role") UserRole role);

    @Query("select u from User u where lower(u.login) = lower(:login)")
    Optional<User> findByLoginIgnoreCase(@Param("login") String login);
}
