package com.johnson.habit.service.serviceImpl;

import com.johnson.habit.auth.util.JwtUtil;
import com.johnson.habit.dto.GoalProfileDTO;
import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.dto.MileStoneDTO;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.Milestone;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.HabitCategory;
import com.johnson.habit.repository.HabitRepository;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.response.exception.DefaultErrorException;
import com.johnson.habit.service.AIHabitGenerationService;
import com.johnson.habit.service.GroupTableService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class AIHabitGenerationServiceImpl implements AIHabitGenerationService {

    private final WebClient webClient;
    private final HabitRepository habitRepository;
    private final ObjectMapper objectMapper;
    private final UserServiceImpl userService;
    private final GroupTableService groupTableService;

    @Value("${gemini.api.key}")
    private String apiKey;

    @Value("${gemini.api.url}")
    private String apiUrl;

    @Override
    public SuccessResponse<HabitDTO> generateHabitForUser(
            String authHeader,
            GoalProfileDTO profile) {

        try {
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                throw new DefaultErrorException("Invalid authorization header");
            }

            String token = authHeader.substring(7);

            String username = JwtUtil.extractUsername(token);

            UserEntity user = userService
                    .getUserProfileByUsername(username)
                    .getData();

            if (user == null) {
                throw new DefaultErrorException("User not found");
            }

            String prompt = buildHabitPrompt(profile, user);

            String response = callGeminiAPI(prompt);

            HabitDTO habitDTO = parseAndSaveHabit(user, response);

            SuccessResponse<HabitDTO> successResponse = new SuccessResponse<>();
            successResponse.setStatusCode(200);
            successResponse.setMessage("Habit generated successfully");
            successResponse.setData(habitDTO);

            return successResponse;

        } catch (DefaultErrorException e) {
            throw e;

        } catch (Exception e) {
            log.error("Failed to generate habit for user", e);
            throw new DefaultErrorException(
                    "Failed to generate habit: " + e.getMessage()
            );
        }
    }
    private String buildHabitPrompt(GoalProfileDTO profile, UserEntity user) {
        return """
        You are an expert habit coach and behavior-change planner.

        Your task is to convert the user's goal into ONE realistic 90-day habit plan.
        The plan must be progressive: start with an easy habit that is achievable
        consistently, then gradually increase the difficulty while remaining realistic.

        USER PROFILE
        Goal: %s
        Age: %d
        Gender: %s

        PLANNING REQUIREMENTS
        1. Create exactly ONE main habit that directly supports the user's goal.
        2. Create exactly 4 progressive milestones.
        3. The milestones must cover the entire 90-day period with no gaps or overlaps:
           - Milestone 1: days 1-14
           - Milestone 2: days 15-30
           - Milestone 3: days 31-60
           - Milestone 4: days 61-90
        4. Each milestone must represent the same core habit, but gradually increase
           the daily target or difficulty.
        5. Milestone 1 must be easy enough for a beginner to maintain consistently.
        6. Every milestone must have a measurable daily target and a clear unit.
        7. Use practical units such as minutes, pages, words, repetitions, servings,
           sessions, steps, or hours when appropriate.
        8. Do not invent unnecessary measurements. Choose the measurement that best
           matches the user's goal.
        9. The plan should be realistic for the user's age and should not recommend
           extreme, unsafe, or overly restrictive behavior.
        10. The habit should be specific enough that the user knows exactly what to
            do each day.
        11. The habit title should be short and actionable.
        12. The habit description should describe the overall behavior, not repeat
            the milestone descriptions.
        13. Select exactly one category from:
            HEALTH_FITNESS,
            MENTAL_WELLNESS,
            LEARNING_EDUCATION,
            CREATIVITY,
            PRODUCTIVITY,
            FINANCE,
            RELATIONSHIPS,
            SPIRITUALITY,
            NUTRITION,
            LIFESTYLE
        14. Use simple english and avoid using big words that might confuse the user.
        

        PROGRESSION RULES
        - Each milestone must build naturally on the previous milestone.
        - Avoid unrealistic jumps in difficulty.
        - Keep the same targetUnit across all milestones whenever possible.
        - dailyTarget must be a positive number.
        - Be very explicit in describing each milestones in its description and make suggestions of how to go about the milestone and everything concerning it
        - If the goal is time-based, use "minutes" or "hours".
        - If the goal is quantity-based, use an appropriate countable unit.
        - If the goal cannot be measured perfectly, choose the simplest reasonable
          daily measurement.

        OUTPUT REQUIREMENTS
        Return ONLY valid JSON.
        Do not include markdown.
        Do not include code fences.
        Do not include explanations before or after the JSON.
        Use double quotes for all JSON property names and string values.
        Do not include trailing commas.
        dailyTarget must be a JSON number, not a string.
        startDay and endDay must be JSON integers.

        REQUIRED JSON STRUCTURE
        {
          "habitTitle": "short actionable habit title",
          "habitDescription": "one sentence describing the overall habit",
          "category": "one valid category from the list above",
          "milestones": [
            {
              "title": "short milestone title",
              "description": "specific action to perform each day",
              "dailyTarget": 10,
              "targetUnit": "minutes",
              "startDay": 1,
              "endDay": 14,
              "phase": 1
            },
            {
              "title": "short milestone title",
              "description": "specific action to perform each day",
              "dailyTarget": 15,
              "targetUnit": "minutes",
              "startDay": 15,
              "endDay": 30,
              "phase": 2
            },
            {
              "title": "short milestone title",
              "description": "specific action to perform each day",
              "dailyTarget": 20,
              "targetUnit": "minutes",
              "startDay": 31,
              "endDay": 60,
              "phase": 3
            },
            {
              "title": "short milestone title",
              "description": "specific action to perform each day",
              "dailyTarget": 30,
              "targetUnit": "minutes",
              "startDay": 61,
              "endDay": 90,
              "phase": 4
            }
          ]
        }

        FINAL VALIDATION BEFORE RESPONDING
        Check that:
        - There is exactly 1 habit.
        - There are exactly 4 milestones.
        - Milestones cover days 1 through 90 continuously.
        - There are no overlapping or missing days.
        - Each milestone has a positive numeric dailyTarget.
        - Each milestone has a non-empty targetUnit.
        - The progression is gradual and realistic.
        - category is one of the allowed values.
        - The response is valid JSON and contains nothing outside the JSON object.

        Generate the plan now.
        """.formatted(
                profile.getRawGoalDescription(),
                user.getAge(),
                user.getGender()
        );
    }

    private String callGeminiAPI(String prompt) {
        try {
            Map<String, Object> part = Map.of("text", prompt);
            Map<String, Object> content = Map.of("parts", List.of(part));
            Map<String, Object> requestBody = Map.of("contents", List.of(content));

            return webClient.post()
                    .uri(apiUrl + "?key=" + apiKey)
                    .header("Content-Type", "application/json")
                    .bodyValue(requestBody)
                    .retrieve()
                    // Safely catch HTTP error status codes (4xx, 5xx) from the server
                    .onStatus(HttpStatusCode::isError, clientResponse ->
                            clientResponse.bodyToMono(String.class).flatMap(errorBody -> {
                                System.err.println("Gemini API Server Error Body: " + errorBody);
                                return Mono.error(new RuntimeException("Gemini API Error: " + clientResponse.statusCode()));
                            })
                    )
                    .bodyToMono(Map.class)
                    .map(res -> {
                        try {
                            List<Map> candidates = (List<Map>) res.get("candidates");
                            if (candidates == null || candidates.isEmpty()) {
                                throw new RuntimeException("No candidates found in Gemini response. Full response: " + res);
                            }

                            Map firstCandidate = candidates.getFirst();
                            Map contentMap = (Map) firstCandidate.get("content");
                            if (contentMap == null) {
                                throw new RuntimeException("Content map missing from candidate structure.");
                            }

                            List<Map> parts = (List<Map>) contentMap.get("parts");
                            if (parts == null || parts.isEmpty()) {
                                throw new RuntimeException("Parts missing from response content.");
                            }

                            return (String) parts.get(0).get("text");
                        } catch (Exception parseException) {
                            System.err.println("Error parsing JSON map response structure: " + res);
                            throw parseException;
                        }
                    })
                    .block();

        } catch (org.springframework.web.reactive.function.client.WebClientResponseException e) {
            System.err.println("WebClient HTTP Error status: " + e.getStatusCode());
            System.err.println("WebClient Response Body: " + e.getResponseBodyAsString());
            e.printStackTrace();
            throw e;
        } catch (Exception e) {
            System.err.println("General Exception occurred in callGeminiAPI: " + e.getMessage());
            e.printStackTrace();
            throw e;
        }
    }


    private HabitDTO parseAndSaveHabit(UserEntity user, String jsonResponse) {
        try {
            String clean = jsonResponse
                    .replace("```json", "")
                    .replace("```", "")
                    .trim();

            JsonNode node = objectMapper.readTree(clean);

            if (!node.hasNonNull("habitTitle")
                    || !node.hasNonNull("habitDescription")
                    || !node.hasNonNull("category")
                    || !node.has("milestones")
                    || !node.get("milestones").isArray()) {
                throw new IllegalArgumentException("Invalid habit JSON structure");
            }

            Habit habit = new Habit();
            habit.setUser(user);
            habit.setTitle(node.get("habitTitle").asText());
            habit.setDescription(node.get("habitDescription").asText());
            String categoryValue = node.get("category").asText().trim().toUpperCase();

            try {
                habit.setCategory(HabitCategory.valueOf(categoryValue));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(
                        "Invalid habit category: " + categoryValue, e
                );
            }

            habit.setTargetDays(90);
            habit.setCurrentStreak(0);
            habit.setLongestStreak(0);
            habit.setActive(true);

            List<Milestone> milestones = new ArrayList<>();

            int phase = 1;

            for (JsonNode m : node.get("milestones")) {

                if (!m.hasNonNull("title")
                        || !m.hasNonNull("description")
                        || !m.hasNonNull("dailyTarget")
                        || !m.hasNonNull("targetUnit")
                        || !m.hasNonNull("startDay")
                        || !m.hasNonNull("endDay")) {
                    throw new IllegalArgumentException(
                            "Invalid milestone structure at phase " + phase
                    );
                }

                Milestone milestone = new Milestone();

                milestone.setHabit(habit);
                milestone.setTitle(m.get("title").asText());
                milestone.setDescription(m.get("description").asText());
                milestone.setDailyTarget(m.get("dailyTarget").asInt());
                milestone.setTargetUnit(m.get("targetUnit").asText());
                milestone.setStartDay(m.get("startDay").asInt());
                milestone.setEndDay(m.get("endDay").asInt());
                milestone.setPhase(phase);
                milestone.setCompleted(false);
                milestone.setActive(phase == 1);

                milestones.add(milestone);

                phase++;
            }

            habit.setMilestones(milestones);

            groupTableService.findGroupByHabitCategory(habit, user);

            return createHabitDTO(habit);

        } catch (Exception e) {
            log.error("Habit generation failed. Gemini response: {}", jsonResponse, e);

            throw new DefaultErrorException(
                    "Failed to parse habit from Gemini: " + e.getMessage()
            );
        }
    }

    private HabitDTO createHabitDTO(Habit habit) {
        HabitDTO habitDTO = new HabitDTO();

        habitDTO.setTitle(habit.getTitle());
        habitDTO.setDescription(habit.getDescription());
        habitDTO.setGroupId(String.valueOf(habit.getGroupId()));

        List<MileStoneDTO> milestoneDTOList = habit.getMilestones()
                .stream()
                .sorted(Comparator.comparing(Milestone::getPhase))
                .map(milestone -> {
                    MileStoneDTO dto = new MileStoneDTO();

                    dto.setTitle(milestone.getTitle());
                    dto.setDescription(milestone.getDescription());
                    dto.setPhase(milestone.getPhase());

                    return dto;
                })
                .toList();

        habitDTO.setMilestones(milestoneDTOList);

        // Find the currently active milestone
        habit.getMilestones()
                .stream()
                .filter(Milestone::isActive)
                .findFirst()
                .ifPresent(activeMilestone -> {
                    habitDTO.setMilestoneTitle(activeMilestone.getTitle());
                    habitDTO.setPhase(String.valueOf(activeMilestone.getPhase()));
                    habitDTO.setTarget(String.valueOf(activeMilestone.getDailyTarget()));
                });

        habitDTO.setStreak(habit.getCurrentStreak());
        habitDTO.setTotalDays(habit.getTargetDays());

        return habitDTO;
    }
}

