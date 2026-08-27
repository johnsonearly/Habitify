package com.johnson.habit.service.serviceImpl;

import com.johnson.habit.auth.util.JwtUtil;
import com.johnson.habit.dto.UserDTO;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.response.exception.DefaultErrorException;
import com.johnson.habit.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;

import static com.johnson.habit.auth.util.JwtUtil.extractUsername;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public SuccessResponse<UserEntity> getUserProfileByUsername(String username) {
        log.info("Getting user profile by username: {}", username);
        SuccessResponse<UserEntity> response = new SuccessResponse<>();
        try {
            response.setData(userRepository.findByUsername(username));
            response.setMessage("Success");
            response.setStatusCode(200);

        } catch (EmptyResultDataAccessException e) {
            response.setStatusCode(400);
            response.setMessage("Username not found");
            response.setData(null);
            throw new DefaultErrorException("User not found");
        }
        return response;

    }

    @Override
    public SuccessResponse<UserEntity> getMe(String token) {
        String username = extractUsername(token);
        username = username.substring(7);
        SuccessResponse<UserEntity> response = new SuccessResponse<>();
        try {
            UserEntity userEntity = userRepository.findByUsername(username);
            if (userEntity == null) {
                response.setStatusCode(404);
                response.setMessage("User not found");
                return response;
            }
            response.setData(userEntity);
            response.setMessage("Success");
            response.setStatusCode(200);
        } catch (RuntimeException e) {
            log.info("Error fetching user profile by username: {}", e.getMessage());
            throw new DefaultErrorException("User not found: " + e.getMessage());
        }
        return response;

    }

    public SuccessResponse<UserDTO> fetchUserProfileByUserName(String username) {
        log.info("Inside fetchUserProfileByUserName - start");
        try {
            UserEntity userEntity = userRepository.findByUsername(username);

            if (userEntity == null) {
                return null;
            }

            log.info("Fetching user profile from database for username {}", username);
            return getResponse(userEntity);
        } catch (Exception e) {
            log.error("Error while fetching user profile from database", e);
            throw new DefaultErrorException(e.getMessage());
        }
    }

    private static @NonNull SuccessResponse<UserDTO> getResponse(UserEntity userEntity) {
        UserDTO userDTO = new UserDTO();
        userDTO.setUsername(userEntity.getUsername());
        userDTO.setEmail(userEntity.getEmail());
        userDTO.setAvatarUrl(userEntity.getAvatarUrl());
        userDTO.setPassword(userEntity.getPassword());
        SuccessResponse<UserDTO> successResponse = new SuccessResponse<>();
        successResponse.setData(userDTO);
        successResponse.setMessage("Successfully fetched user profile");
        successResponse.setStatusCode(200);
        return successResponse;
    }

    public SuccessResponse<UserEntity> createUser(UserDTO userDTO) {
        try {
            log.info("Creating user profile for username {}", userDTO.getUsername());
            if(userRepository.findByUsername(userDTO.getUsername()) != null){

                SuccessResponse successResponse = new SuccessResponse<>();
                successResponse.setMessage("Username already exists");
                successResponse.setStatusCode(99);
                return successResponse;

            }
            UserEntity userEntity = new UserEntity();
            userEntity.setUsername(userDTO.getUsername());
            userEntity.setEmail(userDTO.getEmail());
            userEntity.setPassword(passwordEncoder.encode(userDTO.getPassword()));
            userEntity.setCreatedAt(LocalDateTime.now());
            userEntity.setAvatarUrl(userDTO.getAvatarUrl());
            userEntity.setGender(userDTO.getGender());
            userEntity.setAge(calculateAge(LocalDate.parse(userDTO.getDateOfBirth())));
            userEntity.setName(userDTO.getFirstName() + " " + userDTO.getLastName());

            SuccessResponse<UserEntity> successResponse = new SuccessResponse<>();
            successResponse.setData(userEntity);
            successResponse.setMessage("Successfully created user profile");
            successResponse.setStatusCode(201);
            userRepository.save(userEntity);

            return successResponse;

        } catch (Exception e) {
            log.error("Error while creating user profile for username {}", userDTO.getUsername());
            log.error(e.getMessage());
            throw new DefaultErrorException(e.getMessage());
        }


    }

    private int calculateAge(LocalDate dateOfBirth) {
        LocalDate today = LocalDate.now();

        return Period.between(dateOfBirth, today).getYears();


    }
}
