package com.johnson.habit.repository;

import com.johnson.habit.entity.CompletedChallenge;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface CompletedChallengeRepository extends JpaRepository<CompletedChallenge, UUID> {
    Optional<CompletedChallenge> findByUserUsernameAndWeekStart(String username, LocalDate weekStart);
}
