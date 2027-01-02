package com.johnson.habit.repository;

import com.johnson.habit.entity.EmailConsent;
import com.johnson.habit.entity.enums.EmailKind;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface EmailConsentRepository extends JpaRepository<EmailConsent, UUID> {
    List<EmailConsent> findAllByUserIdAndTypeAndGivenTrueAndWithdrawnAtIsNull(UUID userId, EmailKind.Group type);
}
