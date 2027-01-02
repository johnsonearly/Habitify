package com.johnson.habit.auth.config;

import com.johnson.habit.auth.google.GoogleSignIn;
import com.johnson.habit.auth.util.ClientDate;
import com.johnson.habit.auth.util.JwtFilter;
import com.johnson.habit.service.Admins;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http,
            JwtFilter jwtFilter,
            GoogleSignIn googleSignIn,
            ObjectProvider<ClientRegistrationRepository> registrations,
            CorsConfigurationSource corsConfigurationSource,
            Admins admins
    ) throws Exception {

        http
                // 1. Enable CORS
                .cors(cors -> cors.configurationSource(corsConfigurationSource))

                // 2. Disable CSRF for stateless APIs
                .csrf(csrf -> csrf.disable())

                // 3. Stateless session
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )

                // 4. Authentication entry point
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.sendError(
                                    HttpServletResponse.SC_UNAUTHORIZED,
                                    "Unauthorized"
                            );
                        })
                )

                // 5. Authorization
                .authorizeHttpRequests(auth -> auth

                        // VERY IMPORTANT:
                        // Allow browser CORS preflight requests
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                        // Allow error dispatches
                        .dispatcherTypeMatchers(
                                jakarta.servlet.DispatcherType.FORWARD,
                                jakarta.servlet.DispatcherType.ERROR
                        ).permitAll()

                        // Uptime checks
                        .requestMatchers("/ping").permitAll()

                        // What is going on right now, for people without an account. Nothing personal.
                        .requestMatchers(HttpMethod.GET, "/api/v1/events/open").permitAll()
                        // Adds one to a number
                        .requestMatchers(HttpMethod.POST, "/api/v1/events/open/*/visits").permitAll()

                        // From a link in an email, or from the provider. Each asks for a token or a signature of its own.
                        .requestMatchers("/api/v1/email/open/**").permitAll()

                        // Asked again on every request, so taking someone off the list works right away
                        .requestMatchers("/api/v1/admin/**").access((who, request) ->
                                new AuthorizationDecision(who.get() != null && who.get().isAuthenticated() && admins.isAdmin(who.get().getName())))

                        // Authentication endpoints
                        .requestMatchers(
                                "/auth/**",
                                "/api/auth/**"
                        ).permitAll()

                        // Everything else requires authentication
                        .anyRequest().authenticated()
                )

                // 6. JWT filter
                .addFilterBefore(
                        jwtFilter,
                        UsernamePasswordAuthenticationFilter.class
                );

        // 7. Google sign-in, once a client id is configured (see .env.example)
        if (registrations.getIfAvailable() != null) {
            http.oauth2Login(google -> google
                    .successHandler(googleSignIn)
                    .failureHandler(googleSignIn)
                    .authorizedClientRepository(new KeepNothing()));
        }

        return http.build();
    }


    @Bean
    public CorsConfigurationSource corsConfigurationSource(@Value("${app.frontend-url}") String frontendUrl) {

        CorsConfiguration configuration = new CorsConfiguration();

        // Your Vite frontend
        configuration.setAllowedOrigins(
                List.of(frontendUrl)
        );

        configuration.setAllowedMethods(
                List.of(
                        "GET",
                        "POST",
                        "PUT",
                        "PATCH",
                        "DELETE",
                        "OPTIONS"
                )
        );

        configuration.setAllowedHeaders(
                List.of(
                        "Authorization",
                        "Content-Type",
                        ClientDate.TIMEZONE_HEADER
                )
        );

        // Required because Axios has withCredentials: true
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", configuration);

        return source;
    }

    /** We only ask Google who someone is, so its access tokens are dropped instead of kept in memory. */
    private static final class KeepNothing implements OAuth2AuthorizedClientRepository {
        @Override
        public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String id, Authentication who, HttpServletRequest request) {
            return null;
        }

        @Override
        public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication who, HttpServletRequest request, HttpServletResponse response) {
        }

        @Override
        public void removeAuthorizedClient(String id, Authentication who, HttpServletRequest request, HttpServletResponse response) {
        }
    }
}
