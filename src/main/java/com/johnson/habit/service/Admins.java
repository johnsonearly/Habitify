package com.johnson.habit.service;

import com.johnson.habit.entity.AdminAction;
import com.johnson.habit.repository.AdminActionRepository;
import com.johnson.habit.repository.UserRepository;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Who may use the admin pages: the usernames in ADMIN_USERNAMES. Nobody can become one through the app, and it is checked
 * on every request (SecurityConfig), so taking a name off the list works as soon as the server restarts.
 */
@Service
@Slf4j
public class Admins {
    private final Set<String> usernames;
    private final UserRepository users;
    private final AdminActionRepository actions;

    public Admins(@Value("${app.admin-usernames:}") String usernames, UserRepository users, AdminActionRepository actions) {
        this.usernames = Arrays.stream(usernames.split(",")).map(String::strip).filter(name -> !name.isEmpty()).collect(Collectors.toUnmodifiableSet());
        this.users = users;
        this.actions = actions;
    }

    @PostConstruct
    void check() {
        long missing = usernames.stream().filter(name -> users.findByUsername(name) == null).count();
        if (missing > 0) log.warn("{} of the names in ADMIN_USERNAMES have no account. Nobody can sign up with them while they are on the list", missing);
    }

    public boolean isAdmin(String username) {
        return username != null && usernames.contains(username);
    }

    /** A name on the list without an account would make whoever registers it an admin. In any spelling, to be safe. */
    public boolean isReserved(String username) {
        return username != null && usernames.stream().anyMatch(name -> name.equalsIgnoreCase(username.strip()));
    }

    @Transactional
    public void record(String admin, String action, UUID subjectId, String detail) {
        AdminAction done = new AdminAction();
        done.setAdmin(admin);
        done.setAction(action);
        done.setSubjectId(subjectId);
        done.setDetail(detail == null || detail.length() <= 300 ? detail : detail.substring(0, 300));
        done.setCreatedAt(Instant.now());
        actions.save(done);
    }

    @Transactional(readOnly = true)
    public List<AdminAction> latest() {
        return actions.findTop50ByOrderByCreatedAtDesc();
    }
}
