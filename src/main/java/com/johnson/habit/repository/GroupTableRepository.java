package com.johnson.habit.repository;

import com.johnson.habit.entity.GroupTable;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.HabitCategory;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GroupTableRepository extends JpaRepository<GroupTable, UUID> {
    /** Squads with room that the user isn't already in. Invite-only squads are never offered. */
    @Query("""
            SELECT g FROM GroupTable g
            WHERE g.habitCategory = :category
              AND g.noMembers < 4
              AND (g.inviteOnly IS NULL OR g.inviteOnly = false)
              AND NOT EXISTS (SELECT m FROM GroupMember m WHERE m.group = g AND m.user = :user)
            ORDER BY g.createdAt
            """)
    List<GroupTable> findOpenGroups(@Param("category") HabitCategory category, @Param("user") UserEntity user);

    /** Serialises joins, so two people can't take the last place at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM GroupTable g WHERE g.id = :id")
    Optional<GroupTable> findByIdForUpdate(@Param("id") UUID id);

    Optional<GroupTable> findByInviteCode(String inviteCode);
}
