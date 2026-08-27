package com.johnson.habit.service.serviceImpl;

import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.dto.dashboard.DashboardStatsDTO;
import com.johnson.habit.entity.CheckIn;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.repository.CheckInRepository;
import com.johnson.habit.repository.HabitRepository;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.response.exception.DefaultErrorException;
import com.johnson.habit.service.HabitService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

import static com.johnson.habit.auth.util.JwtUtil.extractUsername;

@Service
@RequiredArgsConstructor
public class HabitServiceImpl implements HabitService {
     private final HabitRepository habitRepository;
     private final CheckInRepository checkInRepository;
     private final UserRepository userRepository;

    @Override
    public SuccessResponse<Habit> createHabit(Habit habit) {
        SuccessResponse<Habit> response = new SuccessResponse<>();
        try {
            habitRepository.save(habit);
            response.setMessage("Habit created");
            response.setStatusCode(200);
            response.setData(habit);
        }catch (Exception e) {
            response.setStatusCode(500);
            response.setMessage(e.getMessage());
            throw new DefaultErrorException("Error while creating Habit " +  e.getMessage());
        }
        return response;
    }

    @Override
    public void deleteHabit(UUID id) {
        Optional<Habit> optionalHabit = habitRepository.findById(id);
        assert optionalHabit.orElse(null) != null;
        habitRepository.delete(optionalHabit.orElse(null));

    }

    @Override
    public SuccessResponse<Habit> updateHabit(Habit habit) {
        SuccessResponse<Habit> response = new SuccessResponse<>();
        try {
            Optional<Habit> optionalHabit = habitRepository.findById(habit.getHabitId());
           if(optionalHabit.isEmpty()) {
               response.setStatusCode(404);
               response.setData(null);
               response.setMessage("Habit with habit id not found ");
           }
           else{

           response.setStatusCode(200);
           response.setData(habit);
           response.setMessage("Habit updated");}
        }catch (Exception e) {
            response.setStatusCode(500);
            response.setMessage(e.getMessage());
            throw new DefaultErrorException("Error while updating Habit " +  e.getMessage());
        }
        return response;

    }

    @Override
    public SuccessResponse<Habit> getHabit(UUID id) {
        SuccessResponse<Habit> response = new SuccessResponse<>();
        try {
            Optional<Habit> optionalHabit = habitRepository.findById(id);
            if (optionalHabit.isEmpty()) {
                response.setStatusCode(404);
                response.setData(null);
                response.setMessage("Habit with habit id not found ");
            }
            else {
                response.setStatusCode(200);
                response.setData(optionalHabit.get());
                response.setMessage("Habit found");
            }
        }catch (Exception e) {
            response.setStatusCode(500);
            response.setMessage(e.getMessage());
            throw new DefaultErrorException("Error while retrieving Habit " +  e.getMessage());
        }
        return response;
    }

    @Transactional
    public String checkInToHabit(UUID habitId) {
        Habit habit = habitRepository.findById(habitId)
                .orElseThrow(() -> new RuntimeException("Habit not found"));

        LocalDate today = LocalDate.now();

        boolean alreadyCheckedIn = checkInRepository.existsByHabitAndCheckInDate(habit, today);
        if (alreadyCheckedIn) {
            return "You have already completed this habit today!";
        }

        CheckIn checkIn = new CheckIn();
        checkIn.setCheckInDate(today.atStartOfDay());
        checkIn.setHabit(habit);
        checkInRepository.save(checkIn);

        // 3. Update Streak Logic
        LocalDate yesterday = today.minusDays(1);
        boolean checkedInYesterday = checkInRepository.existsByHabitAndCheckInDate(habit, yesterday);

        if (checkedInYesterday) {
            // Continuation of streak
            habit.setCurrentStreak(habit.getCurrentStreak() + 1);
        } else {
            habit.setCurrentStreak(1);
        }
        if (habit.getCurrentStreak() > habit.getLongestStreak()) {
            habit.setLongestStreak(habit.getCurrentStreak());
        }

        habitRepository.save(habit);


        UserEntity user = habit.getUser();
        user.setXp(user.getXp() + 10);
        user.setTotalPoints(user.getTotalPoints() + 5);
        user.setCheckins(user.getCheckins() + 1); // Increment overall check-ins


        userRepository.save(user);

        return "Check-in successful! Streak: " + habit.getCurrentStreak();
    }

    @Override
    public SuccessResponse<List<HabitDTO>> getActiveHabits(String token) {
        SuccessResponse<List<HabitDTO>> response = new SuccessResponse<>();
        String username = extractUsername(token);
        UserEntity user = userRepository.findByUsername(username);

        // Fetch the list from Optional, defaulting to an empty list if empty
        List<Habit> habits = habitRepository.findAllByUser(user).orElse(Collections.emptyList());

        // Use Streams to map the entity objects directly to DTOs
        List<HabitDTO> habitDTOList = habits.stream()
                .map(this::parseHabit)
                .toList(); // Use .collect(Collectors.toList()) if using Java 8-15

        // Build the success response consistently
        response.setStatusCode(200);
        response.setMessage(habitDTOList.isEmpty() ? "No habits found" : "Habits found");
        response.setData(habitDTOList);

        return response;
    }

    @Override
    public SuccessResponse<DashboardStatsDTO> getDashboardStats(String token) {
        DashboardStatsDTO dashboardStatsDTO = new DashboardStatsDTO();
        SuccessResponse<DashboardStatsDTO> response = new SuccessResponse<>();
        try {

            String username = extractUsername(token);
            UserEntity user = userRepository.findByUsername(username);
//            dashboardStatsDTO.setActiveHabits(user.getActiveHabits());
            dashboardStatsDTO.setTotalPoints(user.getTotalPoints());
//            dashboardStatsDTO.setCheckedInToday();
            return null;
        } catch (RuntimeException e) {
            throw new RuntimeException(e);
        }
    }

    private HabitDTO parseHabit(Habit habit) {
        HabitDTO habitDTO = new HabitDTO();
        habitDTO.setStreak(habit.getCurrentStreak());
        habitDTO.setDescription(habit.getDescription());
        habitDTO.setTarget(String.valueOf(habit.getTargetDays()));
        habitDTO.setPhase(String.valueOf(habit.getCurrentPhase()));
        habitDTO.setMilestoneTitle(habit.getMilestones().get(habit.getCurrentPhase()).getTitle());

        if (!habit.getCheckIns().isEmpty()
                && LocalDate.now().equals(habit.getCheckIns().getLast())) {
            habitDTO.setCompletedToday(true);
        }

        return habitDTO;
    }

}
