package com.johnson.habit.dto.habit;

import com.johnson.habit.entity.enums.MissReason;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;

@Data
public class SkipRequest {
    /** The planned day that didn't happen: today or a recent day. */
    @NotNull
    private LocalDate date;
    private MissReason reason;
}
