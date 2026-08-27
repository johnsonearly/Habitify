package com.johnson.habit.repository;

import com.johnson.habit.entity.CheckIn;
import com.johnson.habit.entity.Habit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.UUID;

public interface CheckInRepository extends JpaRepository<CheckIn, UUID> {
    boolean existsByHabitAndCheckInDate(Habit habit, LocalDate today);
}
