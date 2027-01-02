package com.johnson.habit.auth.google;

import com.johnson.habit.auth.google.GoogleAccounts.Outcome;
import com.johnson.habit.auth.google.GoogleAccounts.Result;
import com.johnson.habit.auth.util.CookieUtil;
import com.johnson.habit.auth.util.JwtUtil;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import java.io.IOException;

/**
 * What happens when Google sends someone back. Spring Security has already checked the answer. The session
 * travels in the refresh cookie, never in the address, and the frontend then asks /auth/refresh for a token.
 */
@Component
@Slf4j
public class GoogleSignIn implements AuthenticationSuccessHandler, AuthenticationFailureHandler {
    private final GoogleAccounts accounts;
    private final String frontendUrl;

    public GoogleSignIn(GoogleAccounts accounts, @Value("${app.frontend-url}") String frontendUrl) {
        this.accounts = accounts;
        this.frontendUrl = frontendUrl;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response, Authentication auth) throws IOException {
        Outcome outcome;
        try {
            OidcUser google = (OidcUser) auth.getPrincipal();
            Cookie connect = WebUtils.getCookie(request, CookieUtil.CONNECT_COOKIE);
            String username = connect == null ? null : JwtUtil.readConnectToken(connect.getValue());
            outcome = username == null ? accounts.signIn(google) : accounts.connect(username, google);
        } catch (RuntimeException e) {
            log.error("Couldn't finish a Google sign-in", e);
            outcome = new Outcome(Result.FAILED, null);
        }
        if (outcome.username() != null) {
            String token = JwtUtil.generateRefreshToken(outcome.username());
            response.addHeader(HttpHeaders.SET_COOKIE, CookieUtil.createRefreshTokenCookie(token).toString());
        }
        if (outcome.newcomer() != null) {
            String token = JwtUtil.generateSignUpToken(outcome.newcomer());
            response.addHeader(HttpHeaders.SET_COOKIE, CookieUtil.createSignUpCookie(token).toString());
        }
        finish(request, response, outcome.result());
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException e) throws IOException {
        boolean cancelled = e instanceof OAuth2AuthenticationException o && "access_denied".equals(o.getError().getErrorCode());
        if (!cancelled) log.warn("Google sign-in failed: {}", e.getMessage());
        finish(request, response, cancelled ? Result.CANCELLED : Result.FAILED);
    }

    private void finish(HttpServletRequest request, HttpServletResponse response, Result result) throws IOException {
        // Only held the question we asked Google. Our own sessions are tokens.
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
        response.addHeader(HttpHeaders.SET_COOKIE, CookieUtil.clearConnectCookie().toString());
        response.sendRedirect(frontendUrl + "/oauth/callback?result=" + result.name().toLowerCase().replace('_', '-'));
    }
}
