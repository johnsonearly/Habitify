package com.johnson.habit.dto;

import lombok.Data;

import java.time.LocalDate;

@Data
public class UserProfileDTO {
    private String name;
    private int level;
    private int totalPoints;
    private int xp;
    private LocalDate memberSince;
    private boolean googleConnected;

}
