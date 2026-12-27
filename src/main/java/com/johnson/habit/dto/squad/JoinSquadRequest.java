package com.johnson.habit.dto.squad;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.UUID;

@Data
public class JoinSquadRequest {
    public enum Mode {
        MATCH,      // people working on something similar
        INVITE,     // start an invite-only squad for people I know
        CODE        // join with someone's invite code
    }

    @NotNull
    private UUID habitId;
    @NotNull
    private Mode mode;
    private String inviteCode;
    /** For INVITE: what to call the squad. */
    @Size(max = 40)
    private String name;
    /** What the squad may see. Left out, that's only the member's name. */
    private SharingRequest sharing;
}
