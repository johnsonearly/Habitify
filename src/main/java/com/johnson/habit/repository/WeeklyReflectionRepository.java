package com.johnson.habit.repository;

import com.johnson.habit.entity.WeeklyReflection;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface WeeklyReflectionRepository extends JpaRepository<WeeklyReflection, UUID> {
    Optional<WeeklyReflection> findByUserUsernameAndWeekStart(String username, LocalDate weekStart);
}
