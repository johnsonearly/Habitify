package com.johnson.habit.controller;

import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.dto.dashboard.DashboardStatsDTO;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.service.HabitService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/habit")
public class HabitController {
    private final HabitService habitService;

    @PostMapping("/create-habit")
    public ResponseEntity<SuccessResponse<Habit>> createHabit(@RequestBody Habit habit) {
        return ResponseEntity.ok(habitService.createHabit(habit));
    }
    @PutMapping ("/update-habit/{id}")
    public ResponseEntity<SuccessResponse<Habit>> updateHabit(@PathVariable UUID id, @RequestBody Habit habit) {
        return ResponseEntity.ok(habitService.updateHabit(habit));
    }
    @GetMapping("/get-habit/{id}")
    public ResponseEntity<SuccessResponse<Habit>>  getHabit(@PathVariable UUID id) {
        return ResponseEntity.ok(habitService.getHabit(id));
    }
    @GetMapping("/my-active-habit")
    public ResponseEntity<SuccessResponse<List<HabitDTO>>> getActiveHabitForUser(@PathVariable String username, HttpServletRequest request) {
        String token = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (token != null && token.startsWith("Bearer ")) {
            token =  token.substring(7);
        }
        return ResponseEntity.ok(habitService.getActiveHabits(token));
    }

    @GetMapping("/stats")
    public ResponseEntity<SuccessResponse<DashboardStatsDTO>> getDashboardStats(@PathVariable String username, HttpServletRequest request) {
        String token = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (token != null && token.startsWith("Bearer ")) {
            token =  token.substring(7);
        }
        return ResponseEntity.ok(habitService.getDashboardStats(token));
    }





}
