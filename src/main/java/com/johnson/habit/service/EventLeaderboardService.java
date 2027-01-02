package com.johnson.habit.service;

import com.johnson.habit.dto.event.LeaderboardDTO;
import com.johnson.habit.dto.event.LeaderboardDTO.Entry;
import com.johnson.habit.dto.event.LeaderboardDTO.Me;
import com.johnson.habit.entity.EventHabit;
import com.johnson.habit.entity.EventParticipation;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.enums.EventAchievement;
import com.johnson.habit.entity.enums.Lane;
import com.johnson.habit.repository.EventParticipationRepository;
import com.johnson.habit.repository.HabitRepository;
import com.johnson.habit.repository.UserBlockRepository;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.HabitCalendar.Tally;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * People in the same lane, by the share of their planned sessions they did (docs/EVENTS.md). It is worked out from
 * everyone's records each time, so it can't drift from them. Same score, same rank: having more habits is no advantage.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventLeaderboardService {
    private static final int MAX_PAGE = 50;

    private final LiveEvents events;
    private final EventParticipationRepository participations;
    private final HabitRepository habits;
    private final UserBlockRepository blocks;

    private record Standing(EventParticipation participation, EventProgress progress, Tally tally, int toRank) {
        /** Exact, so that 2 of 3 and 4 of 6 are the same and rounding never decides. */
        int compareScore(Standing other) {
            return Long.compare((long) other.tally.done() * tally.counted(), (long) tally.done() * other.tally.counted());
        }
    }

    /** @param lane null for their own */
    public LeaderboardDTO lane(String username, String eventId, Lane lane, int page, int size, LocalDate today) {
        LiveEvents.Definition event = events.find(eventId).orElseThrow(() -> ApiException.notFound("Event not found"));
        EventParticipation own = participations.findByUserUsernameAndEventId(username, eventId).filter(p -> p.getLeftOn() == null)
                .orElseThrow(() -> ApiException.forbidden("This is for people in the event"));
        if (page < 0 || size < 1 || size > MAX_PAGE) throw ApiException.badRequest("Unknown page");
        Lane shown = lane == null ? own.getLane() : lane;
        LocalDate settled = EventProgress.settled(today);

        List<Standing> everyone = standings(participations.findLane(eventId, shown.name()), event, settled, today);
        List<Standing> ranked = everyone.stream().filter(standing -> standing.toRank() == 0)
                .sorted(Comparator.comparing(Function.<Standing>identity(), Standing::compareScore)
                        .thenComparing(standing -> standing.participation().getJoinedOn())
                        .thenComparing(standing -> standing.participation().getId())).toList();
        int[] ranks = new int[ranked.size()];
        for (int i = 0; i < ranks.length; i++) {
            ranks[i] = i > 0 && ranked.get(i).compareScore(ranked.get(i - 1)) == 0 ? ranks[i - 1] : i + 1;
        }

        Set<UUID> hidden = blocks.findHiddenFrom(own.getUser().getId());
        int from = Math.min(ranks.length, page * size);
        int to = Math.min(ranks.length, from + size);
        List<Entry> entries = new ArrayList<>();
        for (int i = from; i < to; i++) entries.add(entry(ranks[i], ranked.get(i), own, hidden));
        Me me = shown == own.getLane() ? me(own, everyone, ranked, ranks) : null;
        return new LeaderboardDTO(shown, everyone.size(), ranked.size(), settled.isAfter(event.endsOn()), page,
                Math.ceilDiv(ranks.length, size), entries, me);
    }

    private List<Standing> standings(List<EventParticipation> lane, LiveEvents.Definition event, LocalDate settled, LocalDate today) {
        Set<UUID> ids = lane.stream().flatMap(p -> p.getHabits().stream()).map(EventHabit::getHabitId).collect(Collectors.toSet());
        Map<UUID, HabitCalendar> calendars = habits.findAllById(ids).stream()
                .collect(Collectors.toMap(Habit::getHabitId, habit -> new HabitCalendar(habit, today)));
        return lane.stream().map(participation -> {
            EventProgress progress = new EventProgress(participation, event);
            Tally tally = progress.tally(calendars, settled);
            return new Standing(participation, progress, tally, Math.max(0, progress.neededToRank(settled) - tally.counted()));
        }).toList();
    }

    private static Entry entry(int rank, Standing standing, EventParticipation own, Set<UUID> hidden) {
        EventParticipation participation = standing.participation();
        List<EventAchievement> achievements = List.copyOf(standing.progress().achievements().keySet());
        return new Entry(rank, participation.getId().equals(own.getId()),
                LiveEventService.displayName(participation, hidden.contains(participation.getUser().getId())),
                standing.progress().stage(), standing.progress().look(), LiveEventService.percent(standing.tally()),
                standing.tally().done(), standing.tally().counted(), standing.progress().xp(), achievements);
    }

    private static Me me(EventParticipation own, List<Standing> everyone, List<Standing> ranked, int[] ranks) {
        Standing mine = everyone.stream().filter(standing -> standing.participation().getId().equals(own.getId())).findFirst().orElseThrow();
        int at = ranked.indexOf(mine);
        Integer rank = at < 0 ? null : ranks[at];
        Double percent = LiveEventService.percent(mine.tally());
        Double toNext = null;
        if (rank != null && rank > 1) {
            Tally next = ranked.get(rank - 2).tally(); // the last one before everybody who shares this rank
            double gap = 100.0 * next.done() / next.counted() - 100.0 * mine.tally().done() / mine.tally().counted();
            toNext = Math.max(0.1, Math.ceil(gap * 10) / 10);
        }
        return new Me(rank, percent, mine.tally().done(), mine.tally().counted(), mine.toRank(), toNext);
    }
}
