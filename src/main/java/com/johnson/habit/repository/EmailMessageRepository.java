package com.johnson.habit.repository;

import com.johnson.habit.entity.EmailMessage;
import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.EmailState;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmailMessageRepository extends JpaRepository<EmailMessage, UUID> {
    boolean existsByDedupeKey(String dedupeKey);

    boolean existsByKindAndToAddressIgnoreCase(EmailKind kind, String toAddress);

    long countByKindAndCreatedAtAfter(EmailKind kind, Instant after);

    long countByUserIdAndKindAndCreatedAtAfter(UUID userId, EmailKind kind, Instant after);

    boolean existsByUserIdAndKindInAndCreatedAtAfter(UUID userId, Collection<EmailKind> kinds, Instant after);

    /** What someone may be waiting for goes first. */
    @Query("SELECT m.id FROM EmailMessage m WHERE m.state = com.johnson.habit.entity.enums.EmailState.QUEUED AND m.nextAttemptAt <= :now "
            + "ORDER BY CASE WHEN m.kind IN (com.johnson.habit.entity.enums.EmailKind.PASSWORD_RESET, com.johnson.habit.entity.enums.EmailKind.EMAIL_CONFIRMATION, "
            + "com.johnson.habit.entity.enums.EmailKind.SECURITY_NOTICE) THEN 0 ELSE 1 END, m.nextAttemptAt LIMIT 100")
    List<UUID> findDue(@Param("now") Instant now);

    /** Takes one. Only one caller gets 1 back, so two servers can't both send it. */
    @Modifying
    @Transactional
    @Query("UPDATE EmailMessage m SET m.state = com.johnson.habit.entity.enums.EmailState.SENDING, m.claimedAt = :now, "
            + "m.firstTriedAt = COALESCE(m.firstTriedAt, :now) WHERE m.id = :id AND m.state = com.johnson.habit.entity.enums.EmailState.QUEUED")
    int claim(@Param("id") UUID id, @Param("now") Instant now);

    @Query("SELECT m.id FROM EmailMessage m WHERE m.state = com.johnson.habit.entity.enums.EmailState.SENDING AND m.claimedAt < :before")
    List<UUID> findStuck(@Param("before") Instant before);

    /** Our own answer and the provider's news can come at the same moment. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM EmailMessage m WHERE m.id = :id")
    Optional<EmailMessage> findForUpdate(@Param("id") UUID id);

    /** Something that was announced too early: it's as if it was never made. What is already on its way stays. */
    @Modifying
    @Query("DELETE FROM EmailMessage m WHERE m.dedupeKey LIKE CONCAT(:start, '%') AND m.state = com.johnson.habit.entity.enums.EmailState.QUEUED")
    void withdraw(@Param("start") String start);

    /** Once nobody can use them any more, the words don't have to be kept. */
    @Modifying
    @Query("UPDATE EmailMessage m SET m.html = NULL, m.plainText = NULL WHERE m.html IS NOT NULL AND m.expiresAt < :now "
            + "AND m.state = com.johnson.habit.entity.enums.EmailState.FAILED")
    void emptyExpired(@Param("now") Instant now);

    interface Count {
        EmailState getState();

        long getTotal();
    }

    @Query("SELECT m.state AS state, COUNT(m) AS total FROM EmailMessage m GROUP BY m.state")
    List<Count> countByState();

    Page<EmailMessage> findAllByOrderByCreatedAtDesc(Pageable page);

    Page<EmailMessage> findAllByStateInOrderByCreatedAtDesc(Collection<EmailState> states, Pageable page);
}
