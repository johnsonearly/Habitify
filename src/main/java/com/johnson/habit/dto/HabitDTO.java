package com.johnson.habit.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalTime;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.johnson.habit.dto.habit.DayDTO;
import com.johnson.habit.dto.habit.ProgressCountDTO;
import com.johnson.habit.dto.reward.RewardDTO;
import com.johnson.habit.entity.enums.CheckInStatus;
import com.johnson.habit.entity.enums.HabitCategory;
import com.johnson.habit.entity.enums.PreferredTime;
import lombok.Data;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class HabitDTO {
    private UUID habitId;
    private String description;
    private String title;
    private HabitCategory category;
    /** 0-based index of the current stage, as text. */
    private String phase;
    private String target;
    private int streak;
    private int longestStreak;
    private boolean completedToday;
    private int totalDays;
    /** Null when the habit isn't shared with a squad. */
    private String groupId;
    private String milestoneTitle;
    /** The current stage's daily amount, e.g. "10 minutes". Null for habits without stages. */
    private String milestoneTarget;
    private List<MileStoneDTO> milestones;

    // The plan
    private int targetMinutes;
    private List<DayOfWeek> scheduledDays;
    private PreferredTime preferredTime;
    private String cue;
    private String location;
    private String minimumAction;
    private String backupPlan;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime plannedAt;
    private Integer reminderMinutesBefore;
    private LocalDate startDate;

    // Where things stand
    private boolean plannedToday;
    /** What was recorded for today, or null. */
    private CheckInStatus todayStatus;
    /** On a break: nothing is planned until the user resumes it. */
    private boolean paused;
    /** Next planned day with nothing recorded yet; today counts. */
    private LocalDate nextDate;
    /** The most recent planned day, within a week, that passed without a record. */
    private LocalDate missedDate;
    /** Free days in the coming week a session can be moved to. */
    private List<LocalDate> rescheduleOptions;
    private List<DayDTO> lastSevenDays;
    private ProgressCountDTO last7Days;
    private ProgressCountDTO last30Days;

    /** Only in the answer to a check-in: what it brought. */
    private RewardDTO reward;
}
