package com.johnson.habit.entity;

import jakarta.persistence.*;
import com.johnson.habit.entity.enums.CheckInStatus;
import com.johnson.habit.entity.enums.MissReason;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Data
@Table(name = "check_in", uniqueConstraints =
        @UniqueConstraint(name = "uk_check_in_habit_date", columnNames = {"habit_id", "check_in_date"}))
public class CheckIn {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne
    @JoinColumn(name = "habit_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Habit habit;
    /** The planned day this record is about, always at start of day. */
    @Column(name = "check_in_date")
    private LocalDateTime  checkInDate;
    private  LocalDateTime createdDate;

    // All nullable: rows written before these columns existed are plain completions.
    @Enumerated(EnumType.STRING)
    private CheckInStatus status;
    @Enumerated(EnumType.STRING)
    private MissReason reason;
    private LocalDate rescheduledTo;

    // What checking in replaced, so that undoing it puts things back exactly.
    @Enumerated(EnumType.STRING)
    private CheckInStatus previousStatus;   // null when nothing was recorded for the day
    @Enumerated(EnumType.STRING)
    private MissReason previousReason;
    private LocalDate previousRescheduledTo;
    private Integer longestStreakBefore;    // null for check-ins from before undo existed

    public CheckInStatus getStatus() {
        return status == null ? CheckInStatus.COMPLETED : status;
    }

}
