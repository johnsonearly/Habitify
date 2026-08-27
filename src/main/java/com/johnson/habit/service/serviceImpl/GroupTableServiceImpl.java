package com.johnson.habit.service.serviceImpl;

import com.johnson.habit.dto.group.GroupMemberDTO;
import com.johnson.habit.dto.group.GroupTableDTO;
import com.johnson.habit.entity.GroupMember;
import com.johnson.habit.entity.GroupTable;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.HabitCategory;
import com.johnson.habit.repository.GroupTableRepository;
import com.johnson.habit.repository.HabitRepository;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.response.exception.DefaultErrorException;
import com.johnson.habit.service.GroupTableService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class GroupTableServiceImpl implements GroupTableService {
    private final GroupTableRepository groupTableRepository;
    private final HabitRepository habitRepository;


    @Override
    public String createGroup(GroupTable group) {
        try{
            GroupTable groupTable =groupTableRepository.save(group);
            return groupTable.getId().toString();

        }catch (Exception e){
            throw new DefaultErrorException(e.getMessage());
        }

    }

    @Override
    public void updateGroup(GroupTable group) {
        Optional<GroupTable> groupTable = groupTableRepository.findById(group.getId());
        if (groupTable.isPresent()) {
            groupTableRepository.save(group);
        }

    }

    @Override
    public void deleteGroup(UUID id) {
        Optional<GroupTable> groupTable = groupTableRepository.findById(id);
        groupTable.ifPresent(groupTableRepository::delete);

    }


    public String findGroupByHabitCategory(Habit habit, UserEntity userEntity) {
        log.info("Inside findGroupByHabitCategory ServiceImpl");

        try {
            HabitCategory habitCategory = habit.getCategory();

            Optional<GroupTable> existingGroup =
                    groupTableRepository.findCategory(habitCategory);

            GroupTable groupTable;

            /*
             * No group exists for this category.
             * Create the first group.
             */
            if (existingGroup.isEmpty()) {

                groupTable = new GroupTable();

                // Use the habit's existing groupId for the new group
                groupTable.setId(habit.getGroupId());

                groupTable.setHabitCategory(habitCategory);
                groupTable.setNoMembers(0);
                groupTable.setName(habitCategory.name() + " SQUAD");

                log.info(
                        "No existing group found for category {}. Creating new group with id {}",
                        habitCategory,
                        groupTable.getId()
                );

            } else {

                groupTable = existingGroup.get();

                /*
                 * Maximum of 4 members per group.
                 * If the current group is full, create a new group.
                 */
                if (groupTable.getNoMembers() >= 4) {

                    log.info(
                            "Group {} is full with {} members. Creating a new {} group.",
                            groupTable.getId(),
                            groupTable.getNoMembers(),
                            habitCategory
                    );

                    groupTable = new GroupTable();

                    // IMPORTANT:
                    // Create a NEW group ID.
                    groupTable.setId(UUID.randomUUID());

                    groupTable.setHabitCategory(habitCategory);
                    groupTable.setNoMembers(0);
                    groupTable.setName(habitCategory.name() + " SQUAD");

                } else {

                    log.info(
                            "Adding user to existing group {}. Current members: {}",
                            groupTable.getId(),
                            groupTable.getNoMembers()
                    );
                }
            }

            /*
             * Add user to the selected group.
             */
            GroupMember groupMember = new GroupMember();
            groupMember.setUser(userEntity);
            groupMember.setHabit(habit.getTitle());
            groupMember.setGroup(groupTable);

            groupTable.getMembers().add(groupMember);

            groupTable.setNoMembers(
                    groupTable.getNoMembers() + 1
            );

            /*
             * Save the group.
             */
            GroupTable savedGroup = groupTableRepository.save(groupTable);

            /*
             * IMPORTANT:
             * Save the actual group ID on the habit.
             */
            habit.setGroupId(savedGroup.getId());

            habitRepository.save(habit);

            log.info(
                    "Habit {} assigned to group {}",
                    habit.getHabitId(),
                    savedGroup.getId()
            );

            return savedGroup.getId().toString();

        } catch (RuntimeException e) {

            log.error(
                    "GroupTableServiceImpl Exception",
                    e
            );

            throw new DefaultErrorException(
                    e.getMessage()
            );
        }
    }

    @Override
    public SuccessResponse<GroupTableDTO> fetchGroup(String id) {
        try {

            UUID groupId;

            try {
                groupId = UUID.fromString(id);
            } catch (IllegalArgumentException e) {
                SuccessResponse<GroupTableDTO> response = new SuccessResponse<>();
                response.setStatusCode(400);
                response.setMessage("Invalid group ID: " + id);
                return response;
            }

            Optional<GroupTable> groupOptional = groupTableRepository.findById(groupId);

            if (groupOptional.isEmpty()) {
                SuccessResponse<GroupTableDTO> response = new SuccessResponse<>();
                response.setStatusCode(404);
                response.setMessage("Group not found with id: " + id);
                return response;
            }

            GroupTable groupTable = groupOptional.get();

            SuccessResponse<GroupTableDTO> successResponse = new SuccessResponse<>();
            GroupTableDTO groupTableDTO = new GroupTableDTO();

            if (groupTable.getMembers() == null || groupTable.getMembers().isEmpty()) {
                successResponse.setMessage("No members in this group");
                successResponse.setStatusCode(99);
                successResponse.setData(groupTableDTO);
                return successResponse;
            }

            // Group title
            groupTableDTO.setGroupTitle(groupTable.getName());

            // Group members
            List<GroupMemberDTO> groupMembersList = new ArrayList<>();

            for (GroupMember groupMember : groupTable.getMembers()) {

                GroupMemberDTO groupMemberDTO = new GroupMemberDTO();

                groupMemberDTO.setName(groupMember.getUser().getName());
                groupMemberDTO.setDescription(groupMember.getHabit());
                groupMemberDTO.setInitials(
                        extractInitials(groupMember.getUser().getName())
                );

                groupMembersList.add(groupMemberDTO);
            }

            groupTableDTO.setGroupMembers(groupMembersList);

            successResponse.setStatusCode(200);
            successResponse.setMessage("Successfully fetched groupTable");
            successResponse.setData(groupTableDTO);

            return successResponse;

        } catch (RuntimeException e) {
            log.error("Error fetching group with id: {}", id, e);
            throw new RuntimeException(e);
        }
    }

    private String extractInitials(String name) {
        String[] parts = name.trim().split("\\s+");

        if (parts.length == 0) {
            return "";
        }

        if (parts.length == 1) {
            return parts[0].substring(0, 1).toUpperCase();
        }

        String firstInitial = parts[0].substring(0, 1);
        String lastInitial = parts[parts.length - 1].substring(0, 1);

        return (firstInitial + lastInitial).toUpperCase();
    }


}


