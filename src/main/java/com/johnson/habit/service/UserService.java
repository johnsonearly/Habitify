package com.johnson.habit.service;

import com.johnson.habit.dto.GuideRequest;
import com.johnson.habit.dto.UserDTO;
import com.johnson.habit.dto.UserProfileDTO;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.response.SuccessResponse;

import java.time.LocalDate;

public interface UserService {
    SuccessResponse<UserDTO> fetchUserProfileByUserName(String username);
    SuccessResponse<UserEntity> createUser(UserDTO userDTO, LocalDate today);
    SuccessResponse<UserEntity> getUserProfileByUsername(String username);
    SuccessResponse<UserEntity> getMe(String token);
    SuccessResponse<UserProfileDTO> fetchme(String token);
    SuccessResponse<Void> finishGuide(String username, GuideRequest.Part part);


}
