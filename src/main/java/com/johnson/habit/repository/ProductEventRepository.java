package com.johnson.habit.repository;

import com.johnson.habit.entity.ProductEvent;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface ProductEventRepository extends JpaRepository<ProductEvent, UUID> {
    List<ProductEvent> findAllByUserIdAndTypeAndCreatedAtBetween(UUID userId, String type, Instant from, Instant to);
}
