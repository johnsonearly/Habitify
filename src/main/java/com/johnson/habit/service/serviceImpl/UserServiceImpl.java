package com.johnson.habit.service.serviceImpl;

import com.johnson.habit.service.Admins;
import com.johnson.habit.service.EventLog;
import com.johnson.habit.service.MinimumAge;
import com.johnson.habit.service.Progression;
import com.johnson.habit.entity.enums.ConsentSource;
import com.johnson.habit.entity.enums.EventType;
import com.johnson.habit.dto.GuideRequest;
import com.johnson.habit.dto.UserDTO;
import com.johnson.habit.dto.UserProfileDTO;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.response.exception.DefaultErrorException;
import com.johnson.habit.service.UserService;
import com.johnson.habit.service.email.AccountCreated;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static com.johnson.habit.auth.util.JwtUtil.extractUsername;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EventLog eventLog;
    private final Admins admins;
    private final ApplicationEventPublisher publisher;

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

    @Override
    public SuccessResponse<UserProfileDTO> fetchme(String token) {

        String username = extractUsername(token);

        SuccessResponse<UserProfileDTO> response = new SuccessResponse<>();

        UserEntity userEntity = userRepository.findByUsername(username);

        if (userEntity == null) {
            response.setStatusCode(404);
            response.setMessage("User not found");
            return response;
        }

        UserProfileDTO userDTO = new UserProfileDTO();

        userDTO.setName(userEntity.getName());
        userDTO.setXp(userEntity.getXp());
        userDTO.setLevel(Progression.level(userEntity.getXp()));
        userDTO.setLevelName(Progression.levelName(userDTO.getLevel()));
        userDTO.setXpIntoLevel(userEntity.getXp() % Progression.XP_PER_LEVEL);
        userDTO.setXpPerLevel(Progression.XP_PER_LEVEL);
        userDTO.setXpPerSession(Progression.XP_PER_SESSION);
        userDTO.setXpPerSmallVersion(Progression.XP_PER_SMALL_VERSION);
        userDTO.setGoogleConnected(userEntity.getGoogleId() != null);
        userDTO.setWelcomeSeen(userEntity.getWelcomedAt() != null);
        userDTO.setTourSeen(userEntity.getTouredAt() != null);
        userDTO.setAdmin(admins.isAdmin(username));
        if (userEntity.getCreatedAt() != null) userDTO.setMemberSince(userEntity.getCreatedAt().toLocalDate());

        response.setData(userDTO);
        response.setMessage("Success");
        response.setStatusCode(200);

        return response;
    }

    @Override
    @Transactional
    public SuccessResponse<Void> finishGuide(String username, GuideRequest.Part part) {
        // Locked like every other write to this row, so a check-in at the same moment keeps its XP.
        UserEntity user = userRepository.findByUsernameForUpdate(username);
        if (part == GuideRequest.Part.WELCOME && user.getWelcomedAt() == null) user.setWelcomedAt(LocalDateTime.now());
        if (part == GuideRequest.Part.TOUR && user.getTouredAt() == null) user.setTouredAt(LocalDateTime.now());
        return SuccessResponse.ok("Noted", null);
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

    public SuccessResponse<UserEntity> createUser(UserDTO userDTO, LocalDate today) {
        try {
            log.info("Creating user profile for username {}", userDTO.getUsername());
            if (userRepository.findByUsername(userDTO.getUsername()) != null || admins.isReserved(userDTO.getUsername())) {
                // Must stop here: registration signs a token for this username next
                throw ApiException.conflict("That username is taken. Try another one.");
            }
            int age = MinimumAge.check(userDTO.getDateOfBirth(), today);
            UserEntity userEntity = new UserEntity();
            userEntity.setUsername(userDTO.getUsername());
            userEntity.setEmail(userDTO.getEmail());
            userEntity.setPassword(passwordEncoder.encode(userDTO.getPassword()));
            userEntity.setCreatedAt(LocalDateTime.now());
            userEntity.setAvatarUrl(userDTO.getAvatarUrl());
            userEntity.setGender(userDTO.getGender());
            userEntity.setAge(age);
            userEntity.setName(userDTO.getFirstName() + " " + userDTO.getLastName());

            SuccessResponse<UserEntity> successResponse = new SuccessResponse<>();
            successResponse.setData(userEntity);
            successResponse.setMessage("Successfully created user profile");
            successResponse.setStatusCode(201);
            userRepository.save(userEntity);
            eventLog.record(userEntity.getId(), EventType.USER_REGISTERED, null);
            publisher.publishEvent(new AccountCreated(userEntity.getId(), userDTO.isEmailUpdates(), ConsentSource.SIGN_UP));

            return successResponse;

        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error while creating user profile for username {}", userDTO.getUsername());
            log.error(e.getMessage());
            throw new DefaultErrorException(e.getMessage());
        }


    }
}
