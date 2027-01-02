package com.johnson.habit.entity;

import com.johnson.habit.entity.enums.Achievement;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/** An achievement someone earned. Kept even if the habit behind it is deleted later. Private to them. */
@Entity
@Data
@Table(name = "user_badge", uniqueConstraints =
        @UniqueConstraint(name = "uk_user_badge_user_achievement", columnNames = {"user_id", "achievement"}))
public class UserBadge {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private UserEntity user;

    /** An Achievement, kept as plain text: for an enum, Hibernate would fix the list of allowed values in the database. */
    @Column(length = 40, nullable = false)
    private String achievement;

    /** The user's own date of the session that earned it. */
    @Column(name = "earned_on", nullable = false)
    private LocalDate earnedOn;

    private LocalDateTime earnedAt = LocalDateTime.now();

    public Achievement getAchievement() {
        return Achievement.valueOf(achievement);
    }

    public void setAchievement(Achievement achievement) {
        this.achievement = achievement.name();
    }
}
