package com.johnson.habit.controller;

import com.johnson.habit.dto.email.AdminEmailDTO.*;
import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.EmailState;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.service.Admins;
import com.johnson.habit.service.email.EmailAdmin;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Only admins get here: SecurityConfig checks that for everything under /api/v1/admin, whatever the website shows. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/email")
public class AdminEmailController {
    private final EmailAdmin emails;
    private final Admins admins;

    @GetMapping("/overview")
    public SuccessResponse<Overview> overview() {
        return SuccessResponse.ok("Overview found", emails.overview());
    }

    @GetMapping("/messages")
    public SuccessResponse<Messages> messages(@RequestParam(required = false) Set<EmailState> state, @RequestParam(defaultValue = "0") int page) {
        return SuccessResponse.ok("Emails found", emails.messages(state, page));
    }

    @PostMapping("/messages/{id}/retry")
    public SuccessResponse<Message> retry(Authentication auth, @PathVariable UUID id) {
        return SuccessResponse.ok("We'll try again", emails.retry(auth.getName(), id));
    }

    @GetMapping("/webhook-problems")
    public SuccessResponse<List<WebhookProblem>> webhookProblems() {
        return SuccessResponse.ok("Problems found", emails.webhookProblems());
    }

    @PostMapping("/test")
    public SuccessResponse<Void> test(Authentication auth, @Valid @RequestBody TestRequest request) {
        emails.test(auth.getName(), request.kind(), request.to());
        return SuccessResponse.ok("The test is on its way", null);
    }

    @GetMapping("/automatic")
    public SuccessResponse<List<Automatic>> automatic() {
        return SuccessResponse.ok("Automatic emails found", emails.automatic());
    }

    @PutMapping("/automatic/{kind}")
    public SuccessResponse<List<Automatic>> turn(Authentication auth, @PathVariable EmailKind kind, @Valid @RequestBody SwitchRequest request) {
        return SuccessResponse.ok("Saved", emails.turn(auth.getName(), kind, request.enabled()));
    }

    @GetMapping("/actions")
    public SuccessResponse<List<Action>> actions() {
        return SuccessResponse.ok("Actions found", admins.latest().stream()
                .map(done -> new Action(done.getCreatedAt(), done.getAdmin(), done.getAction(), done.getSubjectId(), done.getDetail())).toList());
    }
}
