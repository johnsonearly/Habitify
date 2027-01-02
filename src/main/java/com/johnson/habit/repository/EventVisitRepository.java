package com.johnson.habit.repository;

import com.johnson.habit.entity.EventVisit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

public interface EventVisitRepository extends JpaRepository<EventVisit, UUID> {
    /** How many rows there were to add it to: 0 for the first visit of a day. */
    @Transactional
    @Modifying
    @Query("UPDATE EventVisit v SET v.visits = v.visits + 1 WHERE v.eventId = :event AND v.page = :page AND v.visitedOn = :day")
    int add(@Param("event") String event, @Param("page") String page, @Param("day") LocalDate day);
}
