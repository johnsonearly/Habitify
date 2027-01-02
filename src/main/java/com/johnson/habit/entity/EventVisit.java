package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/** How often a page of an event was opened on a day. Only a number: nothing about who it was. */
@Entity
@Data
@Table(name = "event_visit", uniqueConstraints =
        @UniqueConstraint(name = "uk_event_visit", columnNames = {"event_id", "page", "visited_on"}))
public class EventVisit {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "event_id", nullable = false, length = 40)
    private String eventId;

    @Column(nullable = false, length = 20)
    private String page;

    /** In UTC. */
    @Column(name = "visited_on", nullable = false)
    private LocalDate visitedOn;

    private long visits;
}
