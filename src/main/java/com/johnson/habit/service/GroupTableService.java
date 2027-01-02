package com.johnson.habit.service;

import com.johnson.habit.dto.group.GroupTableDTO;
import com.johnson.habit.dto.squad.*;
import com.johnson.habit.entity.GroupTable;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.response.SuccessResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface GroupTableService {
    String createGroup(GroupTable group);
    void updateGroup(GroupTable group);
    void deleteGroup(UUID id);
    String findGroupByHabitCategory(Habit habit, UserEntity userEntity, SharingRequest sharing);
    SuccessResponse<GroupTableDTO> fetchGroup(String username, String id);

    SuccessResponse<List<SquadDTO>> getMySquads(String username, LocalDate today);
    SuccessResponse<List<SquadDTO>> join(String username, JoinSquadRequest request, LocalDate today);
    SuccessResponse<List<SquadDTO>> setSharing(String username, UUID groupId, SharingRequest sharing, LocalDate today);
    SuccessResponse<List<SquadDTO>> setGoal(String username, UUID groupId, SquadGoalRequest goal, LocalDate today);
    SuccessResponse<List<SquadDTO>> cheer(String username, UUID groupId, CheerRequest request, LocalDate today);
    SuccessResponse<List<SquadDTO>> removeMember(String username, UUID groupId, UUID memberId, LocalDate today);
    SuccessResponse<List<SquadDTO>> renewInviteCode(String username, UUID groupId, LocalDate today);
    SuccessResponse<List<SquadDTO>> block(String username, UUID groupId, UUID memberId, LocalDate today);
    SuccessResponse<List<SquadDTO>> report(String username, UUID groupId, UUID memberId, ReportRequest request, LocalDate today);
    /** Called after a full session, in case it completes the squad's weekly goal. */
    void sessionCompleted(Habit habit, LocalDate today);
    /** Called after a full session is taken back, in case the weekly goal is no longer reached. */
    void sessionUndone(Habit habit, LocalDate today);
    void leave(String username, UUID groupId);
    /** Keeps the name the squad sees in step with the habit's own title. */
    void renameSharedHabit(Habit habit);
}
