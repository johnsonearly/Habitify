package com.johnson.habit.repository;

import com.johnson.habit.entity.CheckIn;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CheckInRepository extends JpaRepository<CheckIn, UUID> {
}
