package com.johnson.habit.service;
import com.johnson.habit.entity.Milestone;
import com.johnson.habit.response.SuccessResponse;

import java.util.UUID;

public interface MileStoneService {
    SuccessResponse<Milestone> createMilestone(Milestone milestone);
    SuccessResponse<Milestone>  getMilestoneById(String username, UUID id);
    SuccessResponse<Milestone>  updateMilestone(String username, Milestone milestone);
    SuccessResponse<Milestone>  deleteMilestone(UUID id);

}