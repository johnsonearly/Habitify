package com.johnson.habit.dto.squad;

import com.johnson.habit.entity.enums.ReportReason;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ReportRequest {
    @NotNull
    private ReportReason reason;
}
