package com.johnson.habit.repository;

import com.johnson.habit.entity.EmailSwitch;
import com.johnson.habit.entity.enums.EmailKind;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmailSwitchRepository extends JpaRepository<EmailSwitch, EmailKind> {
}
