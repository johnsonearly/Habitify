package com.johnson.habit.entity;

import com.johnson.habit.entity.enums.GroupCategory;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.UUID;

@Entity
@Data
@Table(name = "group_member")
public class GroupMember {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "group_id")
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private GroupTable group;

    @ManyToOne
    @JoinColumn(name = "user_id")
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private UserEntity user;

    private int position;

    private String habit;

    // What the squad may see. Each is the member's own choice; null (older memberships) means no.
    private Boolean shareTitle;
    private Boolean shareProgress;
    private Boolean shareMilestones;

}
