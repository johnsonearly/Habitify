package com.johnson.habit.repository;

import com.johnson.habit.entity.UserBadge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface UserBadgeRepository extends JpaRepository<UserBadge, UUID> {
    List<UserBadge> findAllByUserUsername(String username);

    /** People who checked in before achievements existed. */
    @Query("SELECT u.username FROM UserEntity u WHERE u.xp > 0 AND NOT EXISTS (SELECT 1 FROM UserBadge b WHERE b.user = u)")
    List<String> findUsernamesWithProgressButNoBadge();
}
