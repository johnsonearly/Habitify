package com.johnson.habit.dto.squad;

import lombok.Data;

import java.util.List;
import java.util.UUID;

@Data
public class SquadDTO {
    private UUID id;
    private String name;
    private String inviteCode;
    private boolean inviteOnly;
    private boolean full;
    /** The signed-in user's habit in this squad. */
    private UUID habitId;
    private String habitTitle;
    /** What the signed-in user lets this squad see. */
    private SharingRequest sharing;
    /** Whoever started an invite-only squad can set its goal, remove members and change the code. */
    private boolean owner;
    private boolean canSetGoal;
    private String weeklyIntention;
    /** Full sessions to do together this week, or null without a shared goal. */
    private Integer weeklyTarget;
    /** Full sessions this week by members who share their check-ins. */
    private int weeklyDone;
    private List<SquadMemberDTO> members;
    private List<SquadActivityDTO> activity;
}
