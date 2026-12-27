package com.johnson.habit.dto.squad;

import com.johnson.habit.entity.enums.Cheer;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/** Something a member chose to share. Skips, small versions, reasons and notes are never included. */
@Data
@AllArgsConstructor
public class SquadActivityDTO {
    private UUID id;
    private String memberName;
    private String initials;
    /** Null when the member keeps the title private. */
    private String habitTitle;
    private boolean currentUser;
    private LocalDate date;
    /** Set when this was the 10th, 25th, 50th... session and the member shares milestones. */
    private Integer milestone;
    private List<CheerDTO> cheers;

    public record CheerDTO(String name, boolean currentUser, Cheer cheer) {
    }
}
