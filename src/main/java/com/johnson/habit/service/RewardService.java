package com.johnson.habit.service;

import com.johnson.habit.dto.reward.AchievementDTO;
import com.johnson.habit.dto.reward.ChallengeDTO;
import com.johnson.habit.dto.reward.RewardDTO;
import com.johnson.habit.entity.CompletedChallenge;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.UserBadge;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.Achievement;
import com.johnson.habit.repository.CompletedChallengeRepository;
import com.johnson.habit.repository.HabitRepository;
import com.johnson.habit.repository.UserBadgeRepository;
import com.johnson.habit.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Saves achievements and finished challenges. The rules are in Achievements and WeeklyChallenge; this compares what
 * they say before and after a check-in, so only what that check-in changed is given, celebrated or taken back.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RewardService {
    private final UserBadgeRepository badges;
    private final CompletedChallengeRepository challenges;
    private final HabitRepository habits;
    private final UserRepository users;
    private final LiveEventService events;

    public record Standing(int xp, Map<Achievement, LocalDate> earned, ChallengeDTO challenge) {
        boolean challengeMet() {
            return challenge != null && challenge.isCompleted();
        }
    }

    /** Where someone is right now. Call it with the user's row locked. */
    public Standing standing(UserEntity user, LocalDate today) {
        List<Habit> all = habits.findAllByUser(user);
        return new Standing(user.getXp(), new Achievements(all, today).earned(), WeeklyChallenge.find(all, today));
    }

    /** After a check-in: saves what is new and says what this check-in brought. */
    public RewardDTO give(UserEntity user, Standing before, LocalDate today) {
        Standing now = standing(user, today);
        // Something reached earlier but never saved is saved too. It isn't news, so it isn't announced.
        List<AchievementDTO> fresh = saveMissing(user, now.earned()).stream()
                .filter(badge -> !before.earned().containsKey(badge.getAchievement()))
                .map(badge -> describe(badge.getAchievement(), badge.getEarnedOn(), null))
                .toList();

        boolean challengeCompleted = false;
        if (now.challengeMet() && finished(user, now.challenge().getWeekStart()).isEmpty()) {
            CompletedChallenge completed = new CompletedChallenge();
            completed.setUser(user);
            completed.setWeekStart(now.challenge().getWeekStart());
            completed.setTarget(now.challenge().getTarget());
            completed.setCompletedOn(today);
            challenges.save(completed);
            challengeCompleted = !before.challengeMet();
        }

        int level = Progression.level(now.xp());
        boolean levelUp = level > Progression.level(before.xp());
        return new RewardDTO(now.xp() - before.xp(), levelUp ? level : null, levelUp ? Progression.levelName(level) : null,
                fresh, challengeCompleted, null);
    }

    /** After undoing a check-in: takes back only what that check-in had earned today. */
    public void takeBack(UserEntity user, Standing before, LocalDate today) {
        Standing now = standing(user, today);
        badges.deleteAll(badges.findAllByUserUsername(user.getUsername()).stream()
                .filter(badge -> badge.getEarnedOn().equals(today)
                        && before.earned().containsKey(badge.getAchievement())
                        && !now.earned().containsKey(badge.getAchievement()))
                .toList());
        finished(user, HabitCalendar.weekStart(today))
                .filter(done -> done.getCompletedOn().equals(today))
                .filter(done -> now.challenge() == null || now.challenge().getDone() < done.getTarget())
                .ifPresent(challenges::delete);
    }

    /** All of them, earned or not, in a fixed order, and after those the events someone finished. */
    @Transactional(readOnly = true)
    public List<AchievementDTO> achievements(String username, LocalDate today) {
        Map<Achievement, LocalDate> earned = badges.findAllByUserUsername(username).stream()
                .collect(Collectors.toMap(UserBadge::getAchievement, UserBadge::getEarnedOn));
        Achievements records = new Achievements(habits.findAllByUser(users.findByUsername(username)), today);
        return Stream.concat(
                Arrays.stream(Achievement.values())
                        .map(achievement -> describe(achievement, earned.get(achievement), records.progress(achievement))),
                events.badges(username).stream()).toList();
    }

    /** This week's challenge, or null. Once finished it stays finished, whatever happens to the plan. */
    @Transactional(readOnly = true)
    public ChallengeDTO challenge(UserEntity user, List<Habit> all, LocalDate today) {
        ChallengeDTO challenge = WeeklyChallenge.find(all, today);
        if (challenge != null) {
            finished(user, challenge.getWeekStart()).ifPresent(done -> {
                challenge.setTarget(done.getTarget());
                challenge.setCompleted(true);
            });
        }
        return challenge;
    }

    /** For people who checked in before achievements existed: saves what their records already show. */
    public void catchUp(String username, LocalDate today) {
        UserEntity user = users.findByUsernameForUpdate(username);
        if (user != null) saveMissing(user, standing(user, today).earned());
    }

    private List<UserBadge> saveMissing(UserEntity user, Map<Achievement, LocalDate> earned) {
        Set<Achievement> saved = badges.findAllByUserUsername(user.getUsername()).stream()
                .map(UserBadge::getAchievement).collect(Collectors.toSet());
        List<UserBadge> missing = new ArrayList<>();
        earned.forEach((achievement, date) -> {
            if (saved.contains(achievement)) return;
            UserBadge badge = new UserBadge();
            badge.setUser(user);
            badge.setAchievement(achievement);
            badge.setEarnedOn(date);
            missing.add(badge);
        });
        return badges.saveAll(missing);
    }

    private Optional<CompletedChallenge> finished(UserEntity user, LocalDate week) {
        return challenges.findByUserUsernameAndWeekStart(user.getUsername(), week);
    }

    private static AchievementDTO describe(Achievement achievement, LocalDate earnedOn, int[] progress) {
        return new AchievementDTO(achievement.name(), achievement.getTitle(), achievement.getCondition(), earnedOn,
                progress == null ? null : progress[0], progress == null ? null : progress[1], null);
    }
}
