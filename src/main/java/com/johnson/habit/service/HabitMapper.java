package com.johnson.habit.service;

import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.dto.MileStoneDTO;
import com.johnson.habit.entity.CheckIn;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.Milestone;
import com.johnson.habit.entity.enums.CheckInStatus;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

public final class HabitMapper {
    private HabitMapper() {
    }

    public static List<Milestone> stages(Habit habit) {
        return habit.getMilestones().stream().sorted(Comparator.comparing(Milestone::getPhase)).toList();
    }

    public static HabitDTO toDTO(Habit habit, LocalDate today) {
        HabitCalendar calendar = new HabitCalendar(habit, today);
        HabitDTO dto = new HabitDTO();

        dto.setHabitId(habit.getHabitId());
        dto.setTitle(habit.getTitle());
        dto.setDescription(habit.getDescription());
        dto.setCategory(habit.getCategory());
        dto.setGroupId(habit.getGroupId() == null ? null : habit.getGroupId().toString());
        dto.setTarget(String.valueOf(habit.getTargetDays()));
        dto.setTotalDays(habit.getTargetDays());
        dto.setPhase(String.valueOf(habit.getCurrentPhase()));

        List<Milestone> stages = stages(habit);
        dto.setMilestones(stages.stream().map(HabitMapper::toDTO).toList());
        if (!stages.isEmpty()) {
            Milestone current = stages.get(Math.clamp(habit.getCurrentPhase(), 0, stages.size() - 1));
            dto.setMilestoneTitle(current.getTitle());
            if (current.getDailyTarget() > 0 && current.getTargetUnit() != null) {
                dto.setMilestoneTarget(current.getDailyTarget() + " " + current.getTargetUnit());
            }
        }

        dto.setTargetMinutes(habit.getTargetMinutes());
        dto.setScheduledDays(calendar.daysOn(today).stream().sorted().toList());
        dto.setPreferredTime(habit.getPreferredTime());
        dto.setCue(habit.getCue());
        dto.setLocation(habit.getLocation());
        dto.setMinimumAction(habit.getMinimumAction());
        dto.setBackupPlan(habit.getBackupPlan());
        dto.setPlannedAt(habit.getPlannedAt());
        dto.setReminderMinutesBefore(habit.getReminderMinutesBefore());
        dto.setStartDate(calendar.start());

        CheckIn record = calendar.record(today);
        dto.setTodayStatus(record == null ? null : record.getStatus());
        dto.setCompletedToday(record != null && record.getStatus() == CheckInStatus.COMPLETED);
        dto.setPaused(calendar.isPaused(today));
        dto.setPlannedToday(calendar.isPlanned(today));
        dto.setNextDate(calendar.next());
        dto.setMissedDate(calendar.missed());
        dto.setRescheduleOptions(calendar.freeDays());

        // The stored streak is only refreshed on check-in, so work it out from the records when reading.
        dto.setStreak(calendar.currentStreak());
        dto.setLongestStreak(Math.max(habit.getLongestStreak(), dto.getStreak()));
        dto.setLastSevenDays(calendar.days(today.minusDays(6), today));
        dto.setLast7Days(calendar.lastDays(7));
        dto.setLast30Days(calendar.lastDays(30));
        return dto;
    }

    private static MileStoneDTO toDTO(Milestone milestone) {
        MileStoneDTO dto = new MileStoneDTO();
        dto.setTitle(milestone.getTitle());
        dto.setDescription(milestone.getDescription());
        dto.setPhase(milestone.getPhase());
        return dto;
    }
}
