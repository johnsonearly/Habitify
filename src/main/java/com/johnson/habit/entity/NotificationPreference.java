package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.*;
import com.johnson.habit.entity.enums.NotificationType;

import java.time.*;
import java.util.UUID;

/**
 * What someone wants to hear about. Everything starts off except reminders, and those only exist for
 * habits where the user picked a time and asked for one.
 */
@Entity
@Data
@Table(name = "notification_preference")
public class NotificationPreference {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private UserEntity user;

    /** IANA zone the user was last seen in, so jobs that run without a request know their local time. */
    @Column(nullable = false)
    private String timezone;

    private boolean habitReminders = true;
    private boolean missedSessions;
    private boolean progress;
    private boolean weeklyReview;
    private boolean squad;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DayOfWeek reviewDay = DayOfWeek.SUNDAY;
    @Column(nullable = false)
    private LocalTime reviewTime = LocalTime.of(18, 0);

    /** Nothing pops up between these. It waits in the app instead. Both null means no quiet hours. */
    private LocalTime quietFrom = LocalTime.of(22, 0);
    private LocalTime quietTo = LocalTime.of(7, 0);

    public boolean allows(NotificationType type) {
        return switch (type) {
            case HABIT_REMINDER -> habitReminders;
            case MISSED_SESSION -> missedSessions;
            case PROGRESS -> progress;
            case WEEKLY_REVIEW -> weeklyReview;
            case SQUAD -> squad;
        };
    }

    public ZoneId zone() {
        return ZoneId.of(timezone);
    }

    public boolean isQuiet(Instant now) {
        if (quietFrom == null || quietTo == null || quietFrom.equals(quietTo)) return false;
        LocalTime time = now.atZone(zone()).toLocalTime();
        boolean afterStart = !time.isBefore(quietFrom);
        boolean beforeEnd = time.isBefore(quietTo);
        return quietFrom.isBefore(quietTo) ? afterStart && beforeEnd : afterStart || beforeEnd;
    }
}
