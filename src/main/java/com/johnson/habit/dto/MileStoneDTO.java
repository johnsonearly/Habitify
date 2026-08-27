package com.johnson.habit.dto;

import lombok.Builder;
import lombok.Data;

@Data
public class MileStoneDTO {

    private String title;
    private String description;
    private int phase;
}
