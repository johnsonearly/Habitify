package com.johnson.habit.repository;

import com.johnson.habit.entity.EmailWebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface EmailWebhookEventRepository extends JpaRepository<EmailWebhookEvent, String> {
    List<EmailWebhookEvent> findTop50ByOutcomeOrderByReceivedAtDesc(EmailWebhookEvent.Outcome outcome);

    EmailWebhookEvent findFirstByOrderByReceivedAtDesc();

    @Modifying
    @Query("DELETE FROM EmailWebhookEvent e WHERE e.receivedAt < :before")
    void deleteOlderThan(@Param("before") Instant before);
}
