package com.johnson.habit.dto;


import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class HabitDTO {
    private String description;
    private String title;
    private String phase;
    private String target;
    private int streak;
    private boolean completedToday;
    private int totalDays = 90;
    private String groupId;
    private String milestoneTitle;
    private List<MileStoneDTO> milestones;

}
