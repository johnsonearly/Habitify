package com.johnson.habit.service;

import com.johnson.habit.dto.GroupMembersDTO;
import com.johnson.habit.dto.group.GroupTableDTO;
import com.johnson.habit.entity.GroupTable;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.HabitCategory;
import com.johnson.habit.response.SuccessResponse;

import java.util.List;
import java.util.UUID;

public interface GroupTableService {
    String createGroup(GroupTable group);
    void updateGroup(GroupTable group);
    void deleteGroup(UUID id);
    String findGroupByHabitCategory(Habit habit, UserEntity userEntity);
    SuccessResponse<GroupTableDTO> fetchGroup(String id);

}
