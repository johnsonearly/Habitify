package com.johnson.habit.repository;

import com.johnson.habit.entity.UserBlock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface UserBlockRepository extends JpaRepository<UserBlock, UUID> {
    boolean existsByBlockerIdAndBlockedId(UUID blockerId, UUID blockedId);

    /** Everyone this user blocked or was blocked by. */
    @Query("SELECT CASE WHEN b.blockerId = :userId THEN b.blockedId ELSE b.blockerId END FROM UserBlock b WHERE b.blockerId = :userId OR b.blockedId = :userId")
    Set<UUID> findHiddenFrom(@Param("userId") UUID userId);
}
