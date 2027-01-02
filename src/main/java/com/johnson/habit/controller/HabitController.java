package com.johnson.habit.controller;

import com.johnson.habit.service.WeeklyReviewService;
import com.johnson.habit.dto.habit.WeeklyReviewDTO;
import com.johnson.habit.dto.habit.WeeklyReflectionRequest;
import java.time.LocalDate;
import com.johnson.habit.auth.util.ClientDate;
import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.dto.dashboard.DashboardStatsDTO;
import com.johnson.habit.dto.habit.*;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.service.HabitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/habit")
public class HabitController {
    private final HabitService habitService;
    private final WeeklyReviewService weeklyReviewService;

    @PostMapping("/create-habit")
    public ResponseEntity<SuccessResponse<HabitDTO>> createHabit(
            Authentication auth, HttpServletRequest request, @Valid @RequestBody HabitPlanRequest plan) {
        return ResponseEntity.ok(habitService.createHabit(auth.getName(), plan, ClientDate.today(request)));
    }

    @PostMapping("/check-in")
    public ResponseEntity<SuccessResponse<HabitDTO>> checkInToHabit(
            Authentication auth, HttpServletRequest request, @Valid @RequestBody CheckInRequest checkIn) {
        return ResponseEntity.ok(habitService.checkInToHabit(auth.getName(), checkIn, ClientDate.today(request)));
    }

    /** Undoes today's check-in. Answers 409 when there is none. */
    @DeleteMapping("/{id}/check-in")
    public ResponseEntity<SuccessResponse<HabitDTO>> undoCheckIn(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id) {
        return ResponseEntity.ok(habitService.undoCheckIn(auth.getName(), id, ClientDate.today(request)));
    }

    @PostMapping("/{id}/skip")
    public ResponseEntity<SuccessResponse<HabitDTO>> skip(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id, @Valid @RequestBody SkipRequest skip) {
        return ResponseEntity.ok(habitService.skip(auth.getName(), id, skip, ClientDate.today(request)));
    }

    @PostMapping("/{id}/reschedule")
    public ResponseEntity<SuccessResponse<HabitDTO>> reschedule(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id, @Valid @RequestBody RescheduleRequest move) {
        return ResponseEntity.ok(habitService.reschedule(auth.getName(), id, move, ClientDate.today(request)));
    }

    @PutMapping("/update-habit/{id}")
    public ResponseEntity<SuccessResponse<HabitDTO>> updateHabit(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id, @Valid @RequestBody HabitPlanRequest plan) {
        return ResponseEntity.ok(habitService.updateHabit(auth.getName(), id, plan, ClientDate.today(request)));
    }

    @PutMapping("/{id}/archive")
    public ResponseEntity<SuccessResponse<HabitDTO>> archiveHabit(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id) {
        return ResponseEntity.ok(habitService.archiveHabit(auth.getName(), id, ClientDate.today(request)));
    }

    @PutMapping("/{id}/pause")
    public ResponseEntity<SuccessResponse<HabitDTO>> pause(Authentication auth, HttpServletRequest request, @PathVariable UUID id) {
        return ResponseEntity.ok(habitService.pause(auth.getName(), id, ClientDate.today(request)));
    }

    @PutMapping("/{id}/resume")
    public ResponseEntity<SuccessResponse<HabitDTO>> resume(Authentication auth, HttpServletRequest request, @PathVariable UUID id) {
        return ResponseEntity.ok(habitService.resume(auth.getName(), id, ClientDate.today(request)));
    }

    /** Permanent. Stopping (archive) keeps the history; this doesn't. */
    @DeleteMapping("/{id}")
    public ResponseEntity<SuccessResponse<Void>> deleteHabit(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id) {
        return ResponseEntity.ok(habitService.deleteHabit(auth.getName(), id, ClientDate.today(request)));
    }

    /** {@code week} is a Monday; left out, it's the latest week worth looking back on. */
    @GetMapping("/weekly-review")
    public ResponseEntity<SuccessResponse<WeeklyReviewDTO>> getWeeklyReview(
            Authentication auth, HttpServletRequest request, @RequestParam(required = false) LocalDate week) {
        return ResponseEntity.ok(weeklyReviewService.review(auth.getName(), week, ClientDate.today(request), ClientDate.zone(request)));
    }

    @PutMapping("/weekly-review")
    public ResponseEntity<SuccessResponse<WeeklyReviewDTO>> saveWeeklyReview(
            Authentication auth, HttpServletRequest request, @Valid @RequestBody WeeklyReflectionRequest reflection) {
        return ResponseEntity.ok(weeklyReviewService.save(auth.getName(), reflection, ClientDate.today(request), ClientDate.zone(request)));
    }

    @GetMapping("/get-habit/{id}")
    public ResponseEntity<SuccessResponse<HabitDTO>> getHabit(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id) {
        return ResponseEntity.ok(habitService.getHabit(auth.getName(), id, ClientDate.today(request)));
    }

    @GetMapping("/{id}/progress")
    public ResponseEntity<SuccessResponse<HabitProgressDTO>> getProgress(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id) {
        return ResponseEntity.ok(habitService.getProgress(auth.getName(), id, ClientDate.today(request)));
    }

    @GetMapping("/my-active-habit")
    public ResponseEntity<SuccessResponse<List<HabitDTO>>> getActiveHabitForUser(Authentication auth, HttpServletRequest request) {
        return ResponseEntity.ok(habitService.getActiveHabits(auth.getName(), ClientDate.today(request)));
    }

    @GetMapping("/stats")
    public ResponseEntity<SuccessResponse<DashboardStatsDTO>> getDashboardStats(Authentication auth, HttpServletRequest request) {
        return ResponseEntity.ok(habitService.getDashboardStats(auth.getName(), ClientDate.today(request)));
    }
}
