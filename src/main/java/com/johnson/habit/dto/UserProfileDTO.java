package com.johnson.habit.dto;

import lombok.Data;

import java.time.LocalDate;

@Data
public class UserProfileDTO {
    private String name;
    private int xp;
    /** Worked out from xp, see Progression. The rest lets the app explain it without repeating the rules. */
    private int level;
    private String levelName;
    private int xpIntoLevel;
    private int xpPerLevel;
    private int xpPerSession;
    private int xpPerSmallVersion;
    private LocalDate memberSince;
    private boolean googleConnected;
    /** Finished or skipped, so the app doesn't offer them again. */
    private boolean welcomeSeen;
    private boolean tourSeen;
    /** Whether to show the way to the admin pages. What they can do there is checked on every request. */
    private boolean admin;

}
