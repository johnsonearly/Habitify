package com.johnson.habit.entity;

import com.johnson.habit.entity.enums.HabitCategory;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Data
public class GroupTable {
    @Id
    private UUID id;

    private String name;

    private String description;

    private int noMembers;

    private String inviteCode;

    /** Started by someone for people they know: never offered to strangers. Null means no. */
    private Boolean inviteOnly;

    /** What the squad is working on together, in the words of whoever started it. Invite-only squads. */
    @Column(length = 120)
    private String weeklyIntention;

    /** Full sessions the squad wants to do together each week. Null means no shared goal. */
    private Integer weeklyTarget;

    @Enumerated(EnumType.STRING)
    private HabitCategory habitCategory;

    @ManyToOne
    @JoinColumn(name = "created_by")
    private UserEntity createdBy;

    @OneToMany(mappedBy = "group", cascade = CascadeType.ALL)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private List<GroupMember> members = new ArrayList<>();

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

}
