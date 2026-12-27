package com.johnson.habit.controller;

import com.johnson.habit.dto.GoalProfileDTO;
import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.service.AIHabitGenerationService;
import com.johnson.habit.auth.util.ClientDate;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/habit")
@RequiredArgsConstructor
@CrossOrigin(
        origins = "${app.frontend-url}",
        allowCredentials = "true"
)
public class AIHabitGenerationController {

    private final AIHabitGenerationService aiHabitGenerationService;

    @PostMapping("/generate-habits")
    public SuccessResponse<HabitDTO> generateHabitsForUser(HttpServletRequest request, @Valid @RequestBody GoalProfileDTO profile) {
        String authHeader =  request.getHeader("Authorization");
        return aiHabitGenerationService.generateHabitForUser(authHeader, profile, ClientDate.today(request));
    }



}
