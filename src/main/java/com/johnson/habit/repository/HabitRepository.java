package com.johnson.habit.repository;

import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HabitRepository extends JpaRepository<Habit, UUID> {
    List<Habit> findAllByUser(UserEntity user);

    /** Ownership is part of the lookup, so someone else's habit looks the same as one that doesn't exist. */
    Optional<Habit> findByHabitIdAndUserUsername(UUID habitId, String username);

    Optional<Habit> findFirstByGroupIdAndUser(UUID groupId, UserEntity user);
}
