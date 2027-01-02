package com.johnson.habit.repository;

import com.johnson.habit.entity.EmailPreference;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmailPreferenceRepository extends JpaRepository<EmailPreference, UUID> {
    Optional<EmailPreference> findByUserId(UUID userId);

    Optional<EmailPreference> findByToken(String token);

    @Query("SELECT p.user.id FROM EmailPreference p WHERE p.reminders = true")
    List<UUID> findUsersWithReminders();

    /** Several accounts can share an address, because addresses typed at sign-up are never checked. */
    @Query("SELECT p FROM EmailPreference p WHERE LOWER(p.user.email) = LOWER(:email)")
    List<EmailPreference> findAllByAddress(@Param("email") String email);

    @Query("SELECT p.user.id FROM EmailPreference p WHERE p.weeklySummary = true OR p.achievements = true")
    List<UUID> findUsersWithDailyKinds();
}
