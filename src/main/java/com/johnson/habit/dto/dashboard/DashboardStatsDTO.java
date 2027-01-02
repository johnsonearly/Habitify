package com.johnson.habit.dto.dashboard;

import com.johnson.habit.dto.habit.InsightDTO;
import java.time.LocalDate;
import com.johnson.habit.dto.habit.ProgressCountDTO;
import com.johnson.habit.dto.habit.WeekDTO;
import com.johnson.habit.dto.reward.ChallengeDTO;
import lombok.Data;

import java.util.List;

@Data
public class DashboardStatsDTO {
    private int activeHabits;
    private int plannedToday;
    private int checkedInToday;
    private ProgressCountDTO last7Days;
    private ProgressCountDTO previous7Days;
    private List<WeekDTO> weeks;
    /** The most useful observation right now, or null when there isn't enough to go on. */
    private InsightDTO insight;
    /** This week's personal challenge, or null when too little is planned. */
    private ChallengeDTO challenge;
    /** What the user decided to focus on this week. */
    private String focus;
    /** Monday of a week that's ready to look back on, or null. */
    private LocalDate reviewWeek;
}
