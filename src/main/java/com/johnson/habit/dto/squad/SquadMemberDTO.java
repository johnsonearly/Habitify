package com.johnson.habit.dto.squad;

import com.johnson.habit.dto.habit.ProgressCountDTO;
import lombok.Data;

import java.util.UUID;

/** Progress fields stay null for members who don't share it. */
@Data
public class SquadMemberDTO {
    private UUID id;
    private String name;
    private String initials;
    private String habitTitle;
    private boolean currentUser;
    private boolean sharing;
    private Boolean checkedInToday;
    private Integer streak;
    private ProgressCountDTO last7Days;
}
