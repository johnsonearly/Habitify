package com.johnson.habit.repository;

import com.johnson.habit.entity.NotificationPreference;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, UUID> {
    Optional<NotificationPreference> findByUserUsername(String username);

    /** People who could be due something from the scheduler. */
    @Query("SELECT p.id FROM NotificationPreference p WHERE p.habitReminders = true OR p.missedSessions = true OR p.weeklyReview = true")
    List<UUID> findIdsWithScheduledTypes();
}
