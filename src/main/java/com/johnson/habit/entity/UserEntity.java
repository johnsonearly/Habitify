package com.johnson.habit.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.johnson.habit.entity.enums.Gender;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Entity
@Data
public class UserEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private String username;
    private String name;
    private String email;
    private  int age;
    @Enumerated(EnumType.STRING)
    private Gender gender;
    private String avatarUrl;
    @OneToMany(cascade = CascadeType.ALL)
    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private List<Habit> habits;
    /** The only stored progression value. The level comes from Progression.level. */
    private int xp;
    @JsonIgnore
    @ToString.Exclude
    private String password;
    /** Google's permanent id for this person, when they sign in with Google. The password is then optional. */
    @Column(unique = true)
    @JsonIgnore
    @ToString.Exclude
    private String googleId;
    private LocalDateTime createdAt = LocalDateTime.now();
    /** When they finished or skipped the welcome. Null means they haven't seen it. */
    @JsonIgnore
    private LocalDateTime welcomedAt;
    /** The same for the dashboard tour. Replaying it changes nothing. */
    @JsonIgnore
    private LocalDateTime touredAt;
    /** When they showed that they read the address above: with a link we sent there, or because Google vouched for it. */
    @JsonIgnore
    private Instant emailVerifiedAt;
    /** Sessions from before this don't get any further. Null while it is still the first password. */
    @JsonIgnore
    private Instant passwordChangedAt;

}
