package com.johnson.habit.entity;

import com.johnson.habit.entity.enums.Lane;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Someone's place in an event (service/LiveEvents). When the event ends isn't copied here, so moving the end date
 * reaches everyone without touching what they did. Private to them.
 */
@Entity
@Data
@Table(name = "event_participation", uniqueConstraints =
        @UniqueConstraint(name = "uk_event_participation_user_event", columnNames = {"user_id", "event_id"}))
public class EventParticipation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private UserEntity user;

    @Column(name = "event_id", nullable = false, length = 40)
    private String eventId;

    /** The user's own date. This day counts already. */
    @Column(name = "joined_on", nullable = false)
    private LocalDate joinedOn;

    /** Days to show up, set when joining: someone who joins late gets a goal that fits the days that are left. */
    private int target;

    /** A Lane, as plain text like the quests. Fixed once the event has begun for them. */
    @Column(nullable = false, length = 20)
    private String lane;

    /** What was planned when they joined, in sessions and over how many days: the pace a ranking asks half of. */
    @Column(name = "planned_sessions", nullable = false)
    private int plannedSessions;
    @Column(name = "planned_days", nullable = false)
    private int plannedDays;

    /** Whether others in the event see their first name. Without it they are "Player" and a number. */
    @Column(name = "show_name", nullable = false)
    private boolean showName;

    /** What they said about it afterwards. */
    @Column(length = 20)
    private String feedback;

    @Column(name = "completed_on")
    private LocalDate completedOn;

    /** Set while they are out. What they did is kept, so coming back continues it instead of earning it twice. */
    @Column(name = "left_on")
    private LocalDate leftOn;

    @OneToMany(mappedBy = "participation", cascade = CascadeType.ALL, orphanRemoval = true)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private List<EventQuest> quests = new ArrayList<>();

    @OneToMany(mappedBy = "participation", cascade = CascadeType.ALL, orphanRemoval = true)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private List<EventHabit> habits = new ArrayList<>();

    /** What they chose to wear, by slot (AvatarItem). A slot that isn't here follows the avatar's stage. */
    @ElementCollection
    @CollectionTable(name = "event_avatar", joinColumns = @JoinColumn(name = "participation_id"))
    @MapKeyColumn(name = "slot", length = 20)
    @Column(name = "item", length = 30, nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Map<String, String> avatar = new HashMap<>();

    public Lane getLane() {
        return Lane.valueOf(lane);
    }

    public void setLane(Lane lane) {
        this.lane = lane.name();
    }
}
