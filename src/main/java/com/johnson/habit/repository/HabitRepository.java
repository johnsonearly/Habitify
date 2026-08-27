package com.johnson.habit.repository;

import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HabitRepository extends JpaRepository<Habit, UUID> {



    Optional<List<Habit>> findAllByUser(UserEntity user);
}
