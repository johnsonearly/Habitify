package com.johnson.habit.controller;

import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping("/me")
    public ResponseEntity<SuccessResponse<UserEntity>> getMe(HttpServletRequest request) {
        String token = request.getHeader("Authorization");
        return ResponseEntity.ok(userService.getMe(token));
    }


}
