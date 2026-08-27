package com.johnson.habit.dto.leaderboard;

import lombok.Data;

@Data
public class LeaderboardMemberDTO {
    private int number;
    private String name;
    private String initials;
    private int streak;
    private int points;
    private boolean isCurrentUser;
}
