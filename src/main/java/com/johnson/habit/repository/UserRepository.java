package com.johnson.habit.repository;

import com.johnson.habit.entity.UserEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface UserRepository extends JpaRepository<UserEntity, UUID> {
    UserEntity findByUsername(String username);

    UserEntity findByGoogleId(String googleId);

    boolean existsByEmailIgnoreCase(String email);

    /** Addresses typed at sign-up aren't checked, so several accounts can have the same one. */
    List<UserEntity> findTop5ByEmailIgnoreCaseOrderByCreatedAtDesc(String email);

    /** Serialises one user's check-ins, so double taps can't record twice or lose points. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserEntity u WHERE u.username = :username")
    UserEntity findByUsernameForUpdate(@Param("username") String username);
}
