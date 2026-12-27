package com.johnson.habit.dto.habit;

import com.johnson.habit.dto.HabitDTO;
import lombok.Data;

import java.util.List;

@Data
public class HabitProgressDTO {
    private HabitDTO habit;
    /** Five full weeks, Monday to Sunday, ending with the current one. */
    private List<DayDTO> days;
    private List<WeekDTO> weeks;
    private ProgressCountDTO last30Days;
    private ProgressCountDTO allTime;
}
