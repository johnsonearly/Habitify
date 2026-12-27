package com.johnson.habit.entity;

import com.johnson.habit.entity.enums.HabitCategory;
import jakarta.persistence.*;
import com.johnson.habit.entity.enums.PreferredTime;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Data
public class Habit {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID habitId;
    private String title;
    @Column(length = 2000)
    private String description;
    @Enumerated(EnumType.STRING)
    private HabitCategory category;
    private int targetDays;
    private int targetHours;
    private int targetMinutes;
    private int currentStreak;
    private int longestStreak;
    private int currentDay = 0;
    /** The squad this habit is shared with, or null when the user is doing it on their own. */
    private UUID groupId;
    private boolean isActive;
    private int currentPhase;

    // The plan around the habit. All optional.
    private String cue;             // completes "After I ...", e.g. "finish breakfast"
    private String location;        // e.g. "at home"
    private String minimumAction;   // the small version for difficult days, e.g. "read one page"
    private String backupPlan;      // another way to fit it in, e.g. "do it before bed"
    private LocalTime plannedAt;    // exact time, for people who want one
    private Integer reminderMinutesBefore;  // null means no reminder; needs plannedAt
    @Enumerated(EnumType.STRING)
    private PreferredTime preferredTime;
    private LocalDate startDate;    // null for habits created before this column existed
    private LocalDate endedOn;      // set when the user stops the habit; history is kept

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private UserEntity user;

    @OneToMany(mappedBy = "habit", cascade = CascadeType.ALL)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private List<Milestone> milestones = new ArrayList<>();

    @OneToMany(mappedBy = "habit", cascade = CascadeType.ALL)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private List<CheckIn> checkIns = new ArrayList<>();

    @OneToMany(mappedBy = "habit", cascade = CascadeType.ALL)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private List<HabitSchedule> schedules = new ArrayList<>();

    @OneToMany(mappedBy = "habit", cascade = CascadeType.ALL, orphanRemoval = true)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private List<HabitPause> pauses = new ArrayList<>();

}
