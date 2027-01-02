package com.johnson.habit.repository;

import com.johnson.habit.entity.Encouragement;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface EncouragementRepository extends JpaRepository<Encouragement, UUID> {
    List<Encouragement> findAllByCheckInIdIn(Collection<UUID> checkInIds);

    Optional<Encouragement> findByCheckInIdAndSenderUsername(UUID checkInId, String username);

    void deleteAllByCheckInId(UUID checkInId);

    @Modifying
    @Query("DELETE FROM Encouragement e WHERE e.checkIn.id IN (SELECT c.id FROM CheckIn c WHERE c.habit.habitId = :habitId)")
    void deleteAllForHabit(@Param("habitId") UUID habitId);
}
