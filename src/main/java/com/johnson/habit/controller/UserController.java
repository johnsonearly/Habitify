package com.johnson.habit.controller;

import com.johnson.habit.auth.util.ClientDate;
import com.johnson.habit.dto.ClientEventRequest;
import com.johnson.habit.dto.GuideRequest;
import com.johnson.habit.dto.reward.AchievementDTO;
import com.johnson.habit.entity.enums.EventType;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.EventLog;
import com.johnson.habit.service.RewardService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import com.johnson.habit.dto.UserProfileDTO;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/user")
@RequiredArgsConstructor
public class UserController {

    /** Things only the client can see. Everything else is recorded where it happens. */
    private static final Set<EventType> CLIENT_EVENTS =
            EnumSet.of(EventType.RECOVERY_STARTED, EventType.WEEKLY_REFLECTION_VIEWED, EventType.NOTIFICATION_OPENED,
                    EventType.ONBOARDING_STARTED, EventType.ONBOARDING_FOCUS_CHOSEN,
                    EventType.LIVE_EVENT_SEEN, EventType.LIVE_EVENT_CARD_MADE,
                    EventType.LIVE_EVENT_JOIN_STARTED, EventType.LEADERBOARD_VIEWED);

    private final UserService userService;
    private final UserRepository userRepository;
    private final EventLog eventLog;
    private final RewardService rewardService;

    @PostMapping("/events")
    public ResponseEntity<SuccessResponse<Void>> recordEvent(Authentication auth, @Valid @RequestBody ClientEventRequest event) {
        if (!CLIENT_EVENTS.contains(event.type())) throw ApiException.badRequest("Unknown event");
        eventLog.record(userRepository.findByUsername(auth.getName()).getId(), event.type(), event.subjectId());
        return ResponseEntity.ok(SuccessResponse.ok("Noted", null));
    }

    /** The introduction is shown once per account, on whichever device it was finished. */
    @PutMapping("/guide")
    public ResponseEntity<SuccessResponse<Void>> finishGuide(Authentication auth, @Valid @RequestBody GuideRequest guide) {
        return ResponseEntity.ok(userService.finishGuide(auth.getName(), guide.done()));
    }

    /** All achievements, earned or not. Only ever the signed-in user's own. */
    @GetMapping("/achievements")
    public ResponseEntity<SuccessResponse<List<AchievementDTO>>> achievements(Authentication auth, HttpServletRequest request) {
        return ResponseEntity.ok(SuccessResponse.ok("Achievements found",
                rewardService.achievements(auth.getName(), ClientDate.today(request))));
    }

    @GetMapping("/me")
    public ResponseEntity<SuccessResponse<UserEntity>> getMe(HttpServletRequest request) {
        String token = request.getHeader("Authorization");
        if (token != null && token.startsWith("Bearer ")) {
            token = token.substring(7);
        }
        return ResponseEntity.ok(userService.getMe(token));
    }

    @GetMapping("/profile")
    public ResponseEntity<SuccessResponse<UserProfileDTO>> fetchProfile(
            HttpServletRequest request) {

        String token = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (token == null || !token.startsWith("Bearer ")) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid or missing authorization token"
            );
        }

        token = token.substring(7).trim();

        return ResponseEntity.ok(userService.fetchme(token));
    }


}
