package com.johnson.habit.repository;

import com.johnson.habit.entity.AccountLink;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AccountLinkRepository extends JpaRepository<AccountLink, UUID> {
    /** Locked, so that one link can't be used twice at the same moment. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM AccountLink l WHERE l.tokenHash = :hash AND l.purpose = :purpose")
    Optional<AccountLink> findForUpdate(@Param("hash") String hash, @Param("purpose") AccountLink.Purpose purpose);

    @Modifying
    @Query("UPDATE AccountLink l SET l.usedAt = :now WHERE l.user.id = :user AND l.purpose = :purpose AND l.usedAt IS NULL")
    void closeAll(@Param("user") UUID user, @Param("purpose") AccountLink.Purpose purpose, @Param("now") Instant now);

    @Modifying
    @Query("DELETE FROM AccountLink l WHERE l.expiresAt < :before")
    void deleteExpired(@Param("before") Instant before);
}
