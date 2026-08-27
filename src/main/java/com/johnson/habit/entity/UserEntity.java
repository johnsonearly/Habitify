package com.johnson.habit.entity;

import com.johnson.habit.entity.enums.Gender;
import jakarta.persistence.*;
import lombok.Data;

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
    private int totalPoints;
    private int level = totalPoints / 300;
    @OneToMany(cascade = CascadeType.ALL)
    private List<Habit> habits;
    private int xp;
    private String password;
    private int checkins;
//    private  int activeHabits;
    private LocalDateTime createdAt = LocalDateTime.now();

}
