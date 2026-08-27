package com.johnson.habit.controller;

import com.johnson.habit.dto.group.GroupTableDTO;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.service.GroupTableService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/group")
@RequiredArgsConstructor
@CrossOrigin(
        origins = "http://localhost:5173",
        allowCredentials = "true"
)
public class GroupController {
    private final GroupTableService groupTableService;

    @GetMapping("/{id}")
    public ResponseEntity<SuccessResponse<GroupTableDTO>> getGroup(@PathVariable String id) {
       return ResponseEntity.ok(groupTableService.fetchGroup(id));
    }
}
