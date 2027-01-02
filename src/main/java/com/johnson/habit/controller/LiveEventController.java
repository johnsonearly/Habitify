package com.johnson.habit.controller;

import com.johnson.habit.auth.util.ClientDate;
import com.johnson.habit.dto.event.LeaderboardDTO;
import com.johnson.habit.dto.event.LiveEventDTO;
import com.johnson.habit.dto.event.ParticipationRequest;
import com.johnson.habit.entity.enums.AvatarItem;
import com.johnson.habit.entity.enums.Lane;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.service.EventLeaderboardService;
import com.johnson.habit.service.LiveEventService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/events")
public class LiveEventController {
    private final LiveEventService events;
    private final EventLeaderboardService leaderboard;

    /** Open to visitors, so it holds nothing about anyone. */
    @GetMapping("/open")
    public ResponseEntity<SuccessResponse<List<LiveEventDTO>>> open(HttpServletRequest request) {
        return ResponseEntity.ok(SuccessResponse.ok("Events found", events.open(ClientDate.today(request))));
    }

    @GetMapping
    public ResponseEntity<SuccessResponse<List<LiveEventDTO>>> mine(Authentication auth, HttpServletRequest request) {
        return ResponseEntity.ok(SuccessResponse.ok("Events found", events.mine(auth.getName(), ClientDate.today(request))));
    }

    /** Counts that a public page was opened. Nothing about the visitor is kept. */
    @PostMapping("/open/{id}/visits")
    public ResponseEntity<SuccessResponse<Void>> visited(HttpServletRequest request, @PathVariable String id, @RequestParam String page) {
        events.visited(id, page, ClientDate.today(request));
        return ResponseEntity.ok(SuccessResponse.ok("Noted", null));
    }

    @PostMapping("/{id}/participation")
    public ResponseEntity<SuccessResponse<LiveEventDTO>> join(
            Authentication auth, HttpServletRequest request, @PathVariable String id, @Valid @RequestBody ParticipationRequest choice) {
        return ResponseEntity.ok(SuccessResponse.ok("You're in",
                events.join(auth.getName(), id, choice, ClientDate.today(request))));
    }

    @PutMapping("/{id}/participation")
    public ResponseEntity<SuccessResponse<LiveEventDTO>> change(
            Authentication auth, HttpServletRequest request, @PathVariable String id, @Valid @RequestBody ParticipationRequest choice) {
        return ResponseEntity.ok(SuccessResponse.ok("Saved",
                events.change(auth.getName(), id, choice, ClientDate.today(request))));
    }

    /** An item for each slot that changes, "NONE" to leave it empty, or "AUTO" for what comes with the stage. */
    @PutMapping("/{id}/participation/avatar")
    public ResponseEntity<SuccessResponse<LiveEventDTO>> dress(
            Authentication auth, HttpServletRequest request, @PathVariable String id, @RequestBody Map<AvatarItem.Slot, String> choices) {
        return ResponseEntity.ok(SuccessResponse.ok("Saved",
                events.dress(auth.getName(), id, choices, ClientDate.today(request))));
    }

    @PutMapping("/{id}/participation/feedback")
    public ResponseEntity<SuccessResponse<Void>> feedback(
            Authentication auth, HttpServletRequest request, @PathVariable String id, @RequestParam String answer) {
        events.feedback(auth.getName(), id, answer, ClientDate.today(request));
        return ResponseEntity.ok(SuccessResponse.ok("Thank you", null));
    }

    /** Only for people in the event. Without a lane it's their own. */
    @GetMapping("/{id}/leaderboard")
    public ResponseEntity<SuccessResponse<LeaderboardDTO>> leaderboard(
            Authentication auth, HttpServletRequest request, @PathVariable String id, @RequestParam(required = false) Lane lane,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(SuccessResponse.ok("Leaderboard found",
                leaderboard.lane(auth.getName(), id, lane, page, size, ClientDate.today(request))));
    }

    @DeleteMapping("/{id}/participation")
    public ResponseEntity<SuccessResponse<Void>> leave(Authentication auth, HttpServletRequest request, @PathVariable String id) {
        events.leave(auth.getName(), id, ClientDate.today(request));
        return ResponseEntity.ok(SuccessResponse.ok("You left", null));
    }
}
