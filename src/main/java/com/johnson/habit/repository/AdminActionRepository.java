package com.johnson.habit.repository;

import com.johnson.habit.entity.AdminAction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AdminActionRepository extends JpaRepository<AdminAction, UUID> {
    List<AdminAction> findTop50ByOrderByCreatedAtDesc();
}
