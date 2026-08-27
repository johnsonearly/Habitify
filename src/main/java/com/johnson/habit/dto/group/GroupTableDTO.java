package com.johnson.habit.dto.group;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.johnson.habit.dto.GroupMembersDTO;
import lombok.Data;

import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class GroupTableDTO {
    private String  id;
    private String groupTitle;
    private List<GroupMemberDTO> groupMembers;

}
