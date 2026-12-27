package com.johnson.habit.controller;

import com.johnson.habit.dto.squad.*;
import com.johnson.habit.auth.util.ClientDate;
import com.johnson.habit.dto.group.GroupTableDTO;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.service.GroupTableService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/group")
@RequiredArgsConstructor
@CrossOrigin(
        origins = "${app.frontend-url}",
        allowCredentials = "true"
)
public class GroupController {
    private final GroupTableService groupTableService;

    @GetMapping("/mine")
    public ResponseEntity<SuccessResponse<List<SquadDTO>>> getMySquads(Authentication auth, HttpServletRequest request) {
        return ResponseEntity.ok(groupTableService.getMySquads(auth.getName(), ClientDate.today(request)));
    }

    @PostMapping("/join")
    public ResponseEntity<SuccessResponse<List<SquadDTO>>> join(
            Authentication auth, HttpServletRequest request, @Valid @RequestBody JoinSquadRequest join) {
        return ResponseEntity.ok(groupTableService.join(auth.getName(), join, ClientDate.today(request)));
    }

    @PutMapping("/{id}/sharing")
    public ResponseEntity<SuccessResponse<List<SquadDTO>>> setSharing(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id, @RequestBody SharingRequest sharing) {
        return ResponseEntity.ok(
                groupTableService.setSharing(auth.getName(), id, sharing, ClientDate.today(request)));
    }

    @PutMapping("/{id}/goal")
    public ResponseEntity<SuccessResponse<List<SquadDTO>>> setGoal(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id, @Valid @RequestBody SquadGoalRequest goal) {
        return ResponseEntity.ok(groupTableService.setGoal(auth.getName(), id, goal, ClientDate.today(request)));
    }

    @PutMapping("/{id}/cheer")
    public ResponseEntity<SuccessResponse<List<SquadDTO>>> cheer(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id, @Valid @RequestBody CheerRequest cheer) {
        return ResponseEntity.ok(groupTableService.cheer(auth.getName(), id, cheer, ClientDate.today(request)));
    }

    @PostMapping("/{id}/invite-code")
    public ResponseEntity<SuccessResponse<List<SquadDTO>>> renewInviteCode(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id) {
        return ResponseEntity.ok(groupTableService.renewInviteCode(auth.getName(), id, ClientDate.today(request)));
    }

    @DeleteMapping("/{id}/members/{memberId}")
    public ResponseEntity<SuccessResponse<List<SquadDTO>>> removeMember(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id, @PathVariable UUID memberId) {
        return ResponseEntity.ok(groupTableService.removeMember(auth.getName(), id, memberId, ClientDate.today(request)));
    }

    @PostMapping("/{id}/members/{memberId}/block")
    public ResponseEntity<SuccessResponse<List<SquadDTO>>> block(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id, @PathVariable UUID memberId) {
        return ResponseEntity.ok(groupTableService.block(auth.getName(), id, memberId, ClientDate.today(request)));
    }

    @PostMapping("/{id}/members/{memberId}/report")
    public ResponseEntity<SuccessResponse<List<SquadDTO>>> report(Authentication auth, HttpServletRequest request,
            @PathVariable UUID id, @PathVariable UUID memberId, @Valid @RequestBody ReportRequest report) {
        return ResponseEntity.ok(groupTableService.report(auth.getName(), id, memberId, report, ClientDate.today(request)));
    }

    /** Leaves the squad and answers with the ones that remain. The habit itself is untouched. */
    @DeleteMapping("/{id}/membership")
    public ResponseEntity<SuccessResponse<List<SquadDTO>>> leave(
            Authentication auth, HttpServletRequest request, @PathVariable UUID id) {
        LocalDate today = ClientDate.today(request);
        groupTableService.leave(auth.getName(), id);
        return ResponseEntity.ok(groupTableService.getMySquads(auth.getName(), today));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SuccessResponse<GroupTableDTO>> getGroup(Authentication auth, @PathVariable String id) {
       return ResponseEntity.ok(groupTableService.fetchGroup(auth.getName(), id));
    }
}
