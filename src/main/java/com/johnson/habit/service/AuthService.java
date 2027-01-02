package com.johnson.habit.service;

import com.johnson.habit.dto.LoginRequestDTO;
import com.johnson.habit.dto.UserDTO;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;

import java.time.LocalDate;

public interface AuthService {
    ResponseEntity<?> login(LoginRequestDTO loginRequest );
    ResponseEntity<?> register(UserDTO user, LocalDate today);
    ResponseEntity<?> refreshAccessToken(HttpServletRequest request);
    ResponseEntity<?> logout();
}
