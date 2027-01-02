package com.johnson.habit.repository;

import com.johnson.habit.entity.Notification;
import com.johnson.habit.entity.enums.NotificationType;
import com.johnson.habit.entity.enums.PushState;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {
    List<Notification> findTop30ByUserUsernameOrderByCreatedAtDesc(String username);

    long countByUserUsernameAndReadAtIsNull(String username);

    boolean existsByUserIdAndDedupeKey(UUID userId, String dedupeKey);

    boolean existsByUserIdAndTypeAndCreatedAtAfter(UUID userId, NotificationType type, Instant after);

    void deleteAllByHabitId(UUID habitId);

    void deleteAllByUserIdAndDedupeKey(UUID userId, String dedupeKey);

    void deleteAllByUserIdAndDedupeKeyStartingWithAndDedupeKeyEndingWith(UUID userId, String start, String end);

    /** Leaves the ones that were read or already pushed. */
    void deleteAllByDedupeKeyAndReadAtIsNullAndPushStateIn(String dedupeKey, Collection<PushState> states);

    @Modifying
    @Query("UPDATE Notification n SET n.readAt = :now WHERE n.readAt IS NULL AND n.user.id = (SELECT u.id FROM UserEntity u WHERE u.username = :username)")
    void markAllRead(@Param("username") String username, @Param("now") Instant now);

    @Query("SELECT n FROM Notification n JOIN FETCH n.user WHERE n.pushState = com.johnson.habit.entity.enums.PushState.PENDING ORDER BY n.createdAt LIMIT 200")
    List<Notification> findPendingPush();

    /** Takes one pending push. Only one caller gets 1 back, so two servers can't both send it. */
    @Modifying
    @Transactional
    @Query("UPDATE Notification n SET n.pushState = com.johnson.habit.entity.enums.PushState.SENDING, n.pushAttempts = n.pushAttempts + 1 WHERE n.id = :id AND n.pushState = com.johnson.habit.entity.enums.PushState.PENDING")
    int claimPush(@Param("id") UUID id);

    @Modifying
    @Transactional
    @Query("UPDATE Notification n SET n.pushState = :state, n.pushedAt = :pushedAt WHERE n.id = :id")
    void finishPush(@Param("id") UUID id, @Param("state") PushState state, @Param("pushedAt") Instant pushedAt);
}
