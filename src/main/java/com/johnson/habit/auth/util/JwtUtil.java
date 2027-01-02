package com.johnson.habit.auth.util;

import com.johnson.habit.auth.google.GoogleAccounts.Newcomer;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.UUID;
import java.util.function.Function;

@Component
public class JwtUtil {

    private static Key key;

    /** The only instance: hands the configured secret to the static methods below. */
    public JwtUtil(@Value("${jwt.secret}") String secret) {
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("Set JWT_SECRET to at least 32 random characters (see .env.example)");
        }
        key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public static String generateToken(String username) {
        return Jwts.builder()
                .setSubject(username)
                .claim("username", username)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 900000))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    public static String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    // 2. Generic helper to extract any claim
    public static <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    // 3. Parse the token using your secret key
    private static Claims extractAllClaims(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(key) // This must be the same 'key' used in generateToken
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    public static Claims validateToken(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(key)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    private static final String CONNECT_PURPOSE = "connect-google";

    /** Says who asked to connect a Google account. Good for five minutes and nothing else. */
    public static String generateConnectToken(String username) {
        return Jwts.builder()
                .setSubject(username)
                .claim("purpose", CONNECT_PURPOSE)
                .setExpiration(new Date(System.currentTimeMillis() + 300000))
                .signWith(key, SignatureAlgorithm.HS256).compact();
    }

    public static String readConnectToken(String token) {
        Claims claims = validateToken(token);
        if (!CONNECT_PURPOSE.equals(claims.get("purpose"))) throw new IllegalArgumentException("Not a connect token");
        return claims.getSubject();
    }

    private static final String SIGN_UP_PURPOSE = "google-sign-up";

    /** Who Google said this is, while we ask for their date of birth. Names no account, so it can't sign anyone in. */
    public static String generateSignUpToken(Newcomer person) {
        return Jwts.builder()
                .claim("purpose", SIGN_UP_PURPOSE)
                .claim("googleId", person.googleId())
                .claim("email", person.email())
                .claim("name", person.name())
                .claim("givenName", person.givenName())
                .setExpiration(new Date(System.currentTimeMillis() + CookieUtil.SIGN_UP_SECONDS * 1000))
                .signWith(key, SignatureAlgorithm.HS256).compact();
    }

    public static Newcomer readSignUpToken(String token) {
        Claims claims = validateToken(token);
        if (!SIGN_UP_PURPOSE.equals(claims.get("purpose"))) throw new IllegalArgumentException("Not a sign-up token");
        return new Newcomer(claims.get("googleId", String.class), claims.get("email", String.class),
                claims.get("name", String.class), claims.get("givenName", String.class));
    }

    public static String generateRefreshToken(String username) {
        return Jwts.builder()
                .setSubject(username)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 604800000))
                .signWith(key, SignatureAlgorithm.HS256).compact();
    }


}
