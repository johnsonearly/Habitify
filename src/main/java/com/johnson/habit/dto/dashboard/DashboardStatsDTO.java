package com.johnson.habit.dto.dashboard;


import lombok.Data;

@Data
public class DashboardStatsDTO {
    private int activeHabits;
    private int checkedInToday;
    private int totalPoints;
}
