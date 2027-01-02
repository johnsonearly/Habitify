package com.johnson.habit.repository;

import com.johnson.habit.entity.EventParticipation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventParticipationRepository extends JpaRepository<EventParticipation, UUID> {
    Optional<EventParticipation> findByUserUsernameAndEventId(String username, String eventId);

    Optional<EventParticipation> findByUserIdAndEventId(UUID userId, String eventId);

    List<EventParticipation> findAllByUserUsername(String username);

    /** Everyone who is in right now, with their name. */
    @Query("SELECT p FROM EventParticipation p JOIN FETCH p.user WHERE p.eventId = :event AND p.lane = :lane AND p.leftOn IS NULL")
    List<EventParticipation> findLane(@Param("event") String event, @Param("lane") String lane);

    @Query("SELECT p.user.id FROM EventParticipation p WHERE p.eventId = :event AND p.leftOn IS NULL")
    List<UUID> findPeopleIn(@Param("event") String event);

    long countByEventIdAndLeftOnIsNull(String eventId);

    long countByEventIdAndCompletedOnIsNotNull(String eventId);

    @Query("SELECT COUNT(q) FROM EventQuest q WHERE q.participation.eventId = :event AND q.participation.leftOn IS NULL AND q.quest = 'SHOW_UP'")
    long countDaysShownUp(@Param("event") String event);
}
