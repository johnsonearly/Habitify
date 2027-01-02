package com.johnson.habit.repository;

import com.johnson.habit.entity.EmailSuppression;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmailSuppressionRepository extends JpaRepository<EmailSuppression, String> {
}
