package com.johnson.habit.controller;

import com.johnson.habit.auth.util.ClientDate;
import com.johnson.habit.auth.util.JwtUtil;
import com.johnson.habit.dto.ConfirmEmailRequest;
import com.johnson.habit.dto.ForgotPasswordRequest;
import com.johnson.habit.dto.LoginRequestDTO;
import com.johnson.habit.dto.ResetPasswordRequest;
import com.johnson.habit.dto.UserDTO;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.service.AccountAccess;
import com.johnson.habit.service.AuthService;
import com.johnson.habit.service.UserService;
import com.johnson.habit.service.serviceImpl.UserServiceImpl;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@CrossOrigin(
        origins = "${app.frontend-url}",
        allowCredentials = "true"
)
public class AuthController {

    private final AuthService authService;
    private final AccountAccess access;

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequestDTO loginRequest) {
            return authService.login(loginRequest);
    }

    @PostMapping("/signup")
    public ResponseEntity<?> register(@Valid @RequestBody UserDTO user, HttpServletRequest request) {

        return authService.register(user, ClientDate.today(request));
    }

    /** The answer is the same whether or not there is such an account. */
    @PostMapping("/password/forgot")
    public SuccessResponse<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        access.forgot(request.login());
        return SuccessResponse.ok("If there's an account, an email is on its way", null);
    }

    @PostMapping("/password/reset")
    public SuccessResponse<Void> resetPassword(@RequestBody ResetPasswordRequest request) {
        access.reset(request.token(), request.password());
        return SuccessResponse.ok("Your password is changed", null);
    }

    @PostMapping("/email/confirm")
    public SuccessResponse<Void> confirmEmail(@RequestBody ConfirmEmailRequest request) {
        access.confirm(request.token());
        return SuccessResponse.ok("Your address is confirmed", null);
    }

    @GetMapping("/refresh")
    public ResponseEntity<?> refreshToken(HttpServletRequest httpServletRequest) {
        return authService.refreshAccessToken(httpServletRequest);
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout() {
        return authService.logout();
    }

}