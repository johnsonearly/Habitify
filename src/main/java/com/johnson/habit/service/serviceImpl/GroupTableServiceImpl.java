package com.johnson.habit.service.serviceImpl;

import com.johnson.habit.dto.habit.ProgressCountDTO;
import com.johnson.habit.dto.squad.*;
import com.johnson.habit.entity.*;
import com.johnson.habit.entity.enums.*;
import com.johnson.habit.repository.*;
import com.johnson.habit.service.EventLog;
import com.johnson.habit.service.SessionMilestones;
import com.johnson.habit.service.notification.NotificationService;
import java.time.Instant;
import com.johnson.habit.dto.group.GroupMemberDTO;
import com.johnson.habit.dto.group.GroupTableDTO;
import com.johnson.habit.dto.habit.DayDTO;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.response.exception.DefaultErrorException;
import com.johnson.habit.service.GroupTableService;
import com.johnson.habit.service.HabitCalendar;
import com.johnson.habit.service.email.SquadGoalReached;
import com.johnson.habit.service.email.SquadGoalUndone;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class GroupTableServiceImpl implements GroupTableService {
    private final GroupTableRepository groupTableRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final HabitRepository habitRepository;
    private final CheckInRepository checkInRepository;
    private final UserRepository userRepository;
    private final EncouragementRepository encouragementRepository;
    private final UserBlockRepository blockRepository;
    private final MemberReportRepository reportRepository;
    private final NotificationService notifications;
    private final EventLog events;
    private final ApplicationEventPublisher publisher;

    private static final int MAX_MEMBERS = 4;
    private static final int MAX_ACTIVITY = 10;
    private static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"; // no look-alikes
    private static final SecureRandom RANDOM = new SecureRandom();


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


    /**
     * Puts the habit in a squad of people working on something similar, starting one if none has room.
     * Only called when the user asked for it.
     */
    @Override
    public String findGroupByHabitCategory(Habit habit, UserEntity userEntity, SharingRequest sharing) {
        HabitCategory category = habit.getCategory();
        Set<UUID> hidden = blockRepository.findHiddenFrom(userEntity.getId());
        for (GroupTable open : groupTableRepository.findOpenGroups(category, userEntity)) {
            if (hasAnyOf(open, hidden)) continue;
            GroupTable group = groupTableRepository.findByIdForUpdate(open.getId()).orElseThrow();
            if (group.getNoMembers() < MAX_MEMBERS) return addMember(group, habit, userEntity, sharing);
        }
        return addMember(newGroup(category, userEntity, null), habit, userEntity, sharing);
    }

    private static boolean hasAnyOf(GroupTable group, Set<UUID> userIds) {
        return group.getMembers().stream().anyMatch(member -> userIds.contains(member.getUser().getId()));
    }

    /** With a name it's an invite-only squad run by its creator; without, an open one for matching. */
    private GroupTable newGroup(HabitCategory category, UserEntity creator, String name) {
        boolean inviteOnly = name != null;
        GroupTable group = new GroupTable();
        group.setId(UUID.randomUUID());
        group.setHabitCategory(category);
        group.setNoMembers(0);
        group.setName(inviteOnly ? name : squadName(category));
        group.setCreatedBy(creator);
        group.setInviteOnly(inviteOnly);
        return group;
    }

    private String addMember(GroupTable group, Habit habit, UserEntity user, SharingRequest sharing) {
        if (group.getInviteCode() == null) group.setInviteCode(newInviteCode());

        GroupMember member = new GroupMember();
        member.setUser(user);
        member.setHabit(habit.getTitle());
        member.setGroup(group);
        applySharing(member, sharing);

        group.getMembers().add(member);
        group.setNoMembers(group.getNoMembers() + 1);
        GroupTable saved = groupTableRepository.save(group);

        habit.setGroupId(saved.getId());
        habitRepository.save(habit);
        events.record(user.getId(), EventType.SQUAD_JOINED, saved.getId());
        announce(saved, user);
        log.info("Habit {} assigned to group {}", habit.getHabitId(), saved.getId());
        return saved.getId().toString();
    }

    /** Whoever was first has been waiting for this. Once per person, however often they leave and come back. */
    private void announce(GroupTable group, UserEntity newcomer) {
        Set<UUID> hidden = blockRepository.findHiddenFrom(newcomer.getId());
        for (GroupMember member : group.getMembers()) {
            UserEntity user = member.getUser();
            if (user.getId().equals(newcomer.getId()) || hidden.contains(user.getId())) continue;
            notifications.notify(user, new NotificationService.Message(NotificationType.SQUAD,
                    "joined:" + group.getId() + ":" + newcomer.getId(), firstName(newcomer) + " joined your squad",
                    "Say hello with a cheer when they check in.", "/squad", null), Instant.now());
        }
    }

    /** Nothing is shared unless the member said so. */
    private static void applySharing(GroupMember member, SharingRequest sharing) {
        member.setShareTitle(sharing != null && sharing.isShareTitle());
        member.setShareProgress(sharing != null && sharing.isShareProgress());
        member.setShareMilestones(sharing != null && sharing.isShareMilestones());
    }

    @Override
    public SuccessResponse<GroupTableDTO> fetchGroup(String username, String id) {
        GroupMember mine = findMembership(username, parseId(id));
        GroupTable group = mine.getGroup();
        Set<UUID> hidden = blockRepository.findHiddenFrom(mine.getUser().getId());

        GroupTableDTO dto = new GroupTableDTO();
        dto.setId(group.getId().toString());
        dto.setGroupTitle(displayName(group));
        dto.setGroupMembers(group.getMembers().stream().filter(member -> !hidden.contains(member.getUser().getId())).map(member -> {
            GroupMemberDTO memberDTO = new GroupMemberDTO();
            memberDTO.setName(member.getUser().getName());
            memberDTO.setDescription(visibleTitle(member, member == mine));
            memberDTO.setInitials(extractInitials(member.getUser().getName()));
            return memberDTO;
        }).toList());
        return SuccessResponse.ok("Successfully fetched groupTable", dto);
    }

    @Override
    public SuccessResponse<List<SquadDTO>> getMySquads(String username, LocalDate today) {
        UserEntity user = userRepository.findByUsername(username);
        if (user == null) throw ApiException.notFound("User not found");
        List<SquadDTO> squads = groupMemberRepository.findAllByUser(user).stream()
                .map(membership -> toSquad(membership, today))
                .sorted(Comparator.comparing(SquadDTO::getHabitTitle, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();
        return SuccessResponse.ok(squads.isEmpty() ? "No squads" : "Squads found", squads);
    }

    @Override
    public SuccessResponse<List<SquadDTO>> join(String username, JoinSquadRequest request, LocalDate today) {
        // Locked so a double tap can't join twice.
        UserEntity user = userRepository.findByUsernameForUpdate(username);
        if (user == null) throw ApiException.notFound("User not found");
        Habit habit = habitRepository.findByHabitIdAndUserUsername(request.getHabitId(), username)
                .filter(Habit::isActive)
                .orElseThrow(() -> ApiException.notFound("Habit not found"));
        if (habit.getGroupId() != null
                && groupMemberRepository.findFirstByGroupIdAndUserUsername(habit.getGroupId(), username).isPresent()) {
            throw ApiException.conflict("This habit is already in a squad");
        }

        switch (request.getMode()) {
            case MATCH -> findGroupByHabitCategory(habit, user, request.getSharing());
            case INVITE -> {
                String name = request.getName() == null || request.getName().isBlank()
                        ? firstName(user) + "'s squad" : request.getName().trim();
                addMember(newGroup(habit.getCategory(), user, name), habit, user, request.getSharing());
            }
            case CODE -> {
                String code = request.getInviteCode() == null ? "" : request.getInviteCode().trim().toUpperCase(Locale.ROOT);
                GroupTable group = groupTableRepository.findByInviteCode(code)
                        .flatMap(found -> groupTableRepository.findByIdForUpdate(found.getId()))
                        // Someone they blocked, or who blocked them, is in there. Say no more than that it can't be found.
                        .filter(found -> !hasAnyOf(found, blockRepository.findHiddenFrom(user.getId())))
                        .orElseThrow(() -> ApiException.notFound("No squad has that code"));
                if (group.getMembers().stream().anyMatch(m -> m.getUser().getId().equals(user.getId()))) {
                    throw ApiException.conflict("You're already in that squad");
                }
                if (group.getNoMembers() >= MAX_MEMBERS) throw ApiException.conflict("That squad is full");
                addMember(group, habit, user, request.getSharing());
            }
        }
        return getMySquads(username, today);
    }

    @Override
    public SuccessResponse<List<SquadDTO>> setSharing(String username, UUID groupId, SharingRequest sharing, LocalDate today) {
        applySharing(findMembership(username, groupId), sharing);
        return getMySquads(username, today);
    }

    @Override
    public void leave(String username, UUID groupId) {
        Optional<GroupMember> found = groupMemberRepository.findFirstByGroupIdAndUserUsername(groupId, username);
        if (found.isEmpty()) return;
        events.record(found.get().getUser().getId(), EventType.SQUAD_LEFT, groupId);
        removeMembership(found.get());
    }

    private void removeMembership(GroupMember membership) {
        GroupTable group = membership.getGroup();
        UUID groupId = group.getId();

        habitRepository.findFirstByGroupIdAndUser(groupId, membership.getUser()).ifPresent(habit -> habit.setGroupId(null));
        group.getMembers().removeIf(member -> member.getId().equals(membership.getId()));
        group.setNoMembers(Math.max(0, group.getNoMembers() - 1));
        // An invite-only squad always has someone who can run it.
        if (group.getCreatedBy() != null && group.getCreatedBy().getId().equals(membership.getUser().getId())
                && !group.getMembers().isEmpty()) {
            group.setCreatedBy(group.getMembers().getFirst().getUser());
        }
        groupMemberRepository.delete(membership);
        groupMemberRepository.flush();
    }

    @Override
    public SuccessResponse<List<SquadDTO>> removeMember(String username, UUID groupId, UUID memberId, LocalDate today) {
        GroupMember mine = requireOwner(username, groupId);
        GroupMember other = findOther(mine, memberId);
        GroupTable group = mine.getGroup();
        removeMembership(other);
        group.setInviteCode(newInviteCode()); // or they could walk straight back in
        return getMySquads(username, today);
    }

    @Override
    public SuccessResponse<List<SquadDTO>> renewInviteCode(String username, UUID groupId, LocalDate today) {
        requireOwner(username, groupId).getGroup().setInviteCode(newInviteCode());
        return getMySquads(username, today);
    }

    @Override
    public SuccessResponse<List<SquadDTO>> setGoal(String username, UUID groupId, SquadGoalRequest goal, LocalDate today) {
        GroupMember mine = findMembership(username, groupId);
        GroupTable group = mine.getGroup();
        if (!canSetGoal(mine)) throw ApiException.forbidden("Only the person who started this squad can change its goal");
        String intention = goal.getIntention() == null || goal.getIntention().isBlank() ? null : goal.getIntention().trim();
        // Matched squads are strangers to each other, so they share a number but no free text.
        if (intention != null && !isInviteOnly(group)) throw ApiException.badRequest("Matched squads can only set a number");
        group.setWeeklyIntention(intention);
        group.setWeeklyTarget(goal.getTarget());
        return getMySquads(username, today);
    }

    @Override
    public SuccessResponse<List<SquadDTO>> cheer(String username, UUID groupId, CheerRequest request, LocalDate today) {
        UserEntity sender = userRepository.findByUsernameForUpdate(username);
        GroupMember mine = findMembership(username, groupId);
        // Only what the squad can already see can be reacted to.
        SquadActivityDTO shown = toSquad(mine, today).getActivity().stream()
                .filter(activity -> activity.getId().equals(request.getActivityId()) && !activity.isCurrentUser())
                .findFirst().orElseThrow(() -> ApiException.notFound("Activity not found"));

        Optional<Encouragement> existing = encouragementRepository.findByCheckInIdAndSenderUsername(shown.getId(), username);
        if (request.getCheer() == null) {
            existing.ifPresent(encouragementRepository::delete);
        } else {
            CheckIn checkIn = checkInRepository.findById(shown.getId()).orElseThrow();
            Encouragement encouragement = existing.orElseGet(Encouragement::new);
            encouragement.setSender(sender);
            encouragement.setCheckIn(checkIn);
            encouragement.setCheer(request.getCheer());
            encouragementRepository.save(encouragement);
            if (existing.isEmpty()) {
                events.record(sender.getId(), EventType.ENCOURAGEMENT_SENT, groupId);
                notifications.notify(checkIn.getHabit().getUser(), new NotificationService.Message(NotificationType.SQUAD,
                        "cheer:" + sender.getId() + ":" + checkIn.getId(),
                        firstName(sender) + ": " + words(request.getCheer()), "About " + checkIn.getHabit().getTitle() + ".",
                        "/squad", checkIn.getHabit().getHabitId()), Instant.now());
            }
        }
        return getMySquads(username, today);
    }

    @Override
    public SuccessResponse<List<SquadDTO>> block(String username, UUID groupId, UUID memberId, LocalDate today) {
        GroupMember mine = findMembership(username, groupId);
        block(mine, findOther(mine, memberId));
        return getMySquads(username, today);
    }

    /** Keeps the report for review and blocks the person, so the reporter doesn't have to wait for anyone. */
    @Override
    public SuccessResponse<List<SquadDTO>> report(String username, UUID groupId, UUID memberId, ReportRequest request, LocalDate today) {
        GroupMember mine = findMembership(username, groupId);
        GroupMember other = findOther(mine, memberId);
        MemberReport report = new MemberReport();
        report.setReporterId(mine.getUser().getId());
        report.setReportedId(other.getUser().getId());
        report.setGroupId(groupId);
        report.setReason(request.getReason());
        reportRepository.save(report);
        block(mine, other);
        return getMySquads(username, today);
    }

    private void block(GroupMember mine, GroupMember other) {
        UUID me = mine.getUser().getId();
        UUID them = other.getUser().getId();
        if (blockRepository.existsByBlockerIdAndBlockedId(me, them)) return;
        UserBlock block = new UserBlock();
        block.setBlockerId(me);
        block.setBlockedId(them);
        blockRepository.save(block);
    }

    /** Tells the squad once a week when it reaches its shared goal. */
    @Override
    public void sessionCompleted(Habit habit, LocalDate today) {
        if (habit.getGroupId() == null) return;
        GroupTable group = groupTableRepository.findById(habit.getGroupId()).orElse(null);
        if (group == null || group.getWeeklyTarget() == null || weeklyDone(group, today) < group.getWeeklyTarget()) return;
        for (GroupMember member : group.getMembers()) {
            notifications.notify(member.getUser(), new NotificationService.Message(NotificationType.SQUAD,
                    goalKey(group, today), displayName(group) + " reached its weekly goal",
                    group.getWeeklyTarget() + " sessions together. Nice work, everyone.", "/squad", null), Instant.now());
        }
        publisher.publishEvent(new SquadGoalReached(group.getId(), displayName(group), group.getWeeklyTarget(), HabitCalendar.weekStart(today),
                group.getMembers().stream().map(member -> member.getUser().getId()).toList()));
    }

    @Override
    public void sessionUndone(Habit habit, LocalDate today) {
        if (habit.getGroupId() == null) return;
        GroupTable group = groupTableRepository.findById(habit.getGroupId()).orElse(null);
        if (group == null || group.getWeeklyTarget() == null || weeklyDone(group, today) >= group.getWeeklyTarget()) return;
        notifications.withdrawUnseen(goalKey(group, today));
        publisher.publishEvent(new SquadGoalUndone(group.getId(), HabitCalendar.weekStart(today)));
    }

    private static String goalKey(GroupTable group, LocalDate today) {
        return "goal:" + group.getId() + ":" + HabitCalendar.weekStart(today);
    }

    private int weeklyDone(GroupTable group, LocalDate today) {
        LocalDate week = HabitCalendar.weekStart(today);
        return group.getMembers().stream()
                .filter(member -> Boolean.TRUE.equals(member.getShareProgress()))
                .map(member -> habitRepository.findFirstByGroupIdAndUser(group.getId(), member.getUser()))
                .flatMap(Optional::stream)
                .mapToInt(habit -> new HabitCalendar(habit, today).count(week, today).getCompleted())
                .sum();
    }

    private static boolean isInviteOnly(GroupTable group) {
        return Boolean.TRUE.equals(group.getInviteOnly());
    }

    private static boolean isOwner(GroupMember member) {
        GroupTable group = member.getGroup();
        return isInviteOnly(group) && group.getCreatedBy() != null
                && group.getCreatedBy().getId().equals(member.getUser().getId());
    }

    private static boolean canSetGoal(GroupMember member) {
        return isOwner(member) || !isInviteOnly(member.getGroup());
    }

    private GroupMember requireOwner(String username, UUID groupId) {
        GroupMember mine = findMembership(username, groupId);
        if (!isOwner(mine)) throw ApiException.forbidden("Only the person who started this squad can do that");
        return mine;
    }

    private GroupMember findOther(GroupMember mine, UUID memberId) {
        return groupMemberRepository.findByIdAndGroupId(memberId, mine.getGroup().getId())
                .filter(member -> !member.getId().equals(mine.getId()))
                .orElseThrow(() -> ApiException.notFound("Member not found"));
    }

    private static String visibleTitle(GroupMember member, boolean currentUser) {
        return currentUser || Boolean.TRUE.equals(member.getShareTitle()) ? member.getHabit() : null;
    }

    private static String words(Cheer cheer) {
        return switch (cheer) {
            case PROUD -> "Proud of you";
            case KEEP_GOING -> "Keep going";
            case ME_TOO -> "I'm doing this too";
            case LETS_GO -> "Let's go";
        };
    }

    @Override
    public void renameSharedHabit(Habit habit) {
        if (habit.getGroupId() == null) return;
        groupMemberRepository.findFirstByGroupIdAndUserUsername(habit.getGroupId(), habit.getUser().getUsername())
                .ifPresent(member -> member.setHabit(habit.getTitle()));
    }

    private SquadDTO toSquad(GroupMember mine, LocalDate today) {
        GroupTable group = mine.getGroup();
        SquadDTO squad = new SquadDTO();
        squad.setId(group.getId());
        squad.setName(displayName(group));
        squad.setInviteCode(group.getInviteCode());
        squad.setInviteOnly(isInviteOnly(group));
        squad.setOwner(isOwner(mine));
        squad.setCanSetGoal(canSetGoal(mine));
        squad.setWeeklyIntention(group.getWeeklyIntention());
        squad.setWeeklyTarget(group.getWeeklyTarget());
        squad.setWeeklyDone(weeklyDone(group, today));
        squad.setFull(group.getNoMembers() >= MAX_MEMBERS);
        squad.setHabitTitle(mine.getHabit());
        SharingRequest mySharing = new SharingRequest();
        mySharing.setShareTitle(Boolean.TRUE.equals(mine.getShareTitle()));
        mySharing.setShareProgress(Boolean.TRUE.equals(mine.getShareProgress()));
        mySharing.setShareMilestones(Boolean.TRUE.equals(mine.getShareMilestones()));
        squad.setSharing(mySharing);

        List<SquadMemberDTO> members = new ArrayList<>();
        List<SquadActivityDTO> activity = new ArrayList<>();
        Set<UUID> hidden = blockRepository.findHiddenFrom(mine.getUser().getId());
        for (GroupMember member : group.getMembers()) {
            if (hidden.contains(member.getUser().getId())) continue;
            boolean currentUser = member.getId().equals(mine.getId());
            boolean sharing = Boolean.TRUE.equals(member.getShareProgress());
            boolean milestones = Boolean.TRUE.equals(member.getShareMilestones());
            Optional<Habit> habit = habitRepository.findFirstByGroupIdAndUser(group.getId(), member.getUser());
            if (currentUser) habit.ifPresent(h -> squad.setHabitId(h.getHabitId()));

            SquadMemberDTO dto = new SquadMemberDTO();
            dto.setId(member.getId());
            dto.setName(member.getUser().getName());
            dto.setInitials(extractInitials(dto.getName()));
            dto.setHabitTitle(visibleTitle(member, currentUser));
            dto.setCurrentUser(currentUser);
            dto.setSharing(sharing);
            if (habit.isPresent()) {
                HabitCalendar calendar = new HabitCalendar(habit.get(), today);
                if (sharing) {
                    dto.setCheckedInToday(calendar.state(today) == DayDTO.State.COMPLETED);
                    dto.setStreak(calendar.currentStreak());
                    ProgressCountDTO week = calendar.lastDays(7);
                    dto.setLast7Days(new ProgressCountDTO(week.getPlanned(), week.getCompleted(), 0, 0, 0));
                }
                calendar.days(today.minusDays(6), today).stream()
                        .filter(day -> day.getState() == DayDTO.State.COMPLETED)
                        .forEach(day -> {
                            int number = calendar.sessionNumber(day.getDate());
                            Integer milestone = milestones && SessionMilestones.isMilestone(number) ? number : null;
                            if (!sharing && milestone == null) return;
                            activity.add(new SquadActivityDTO(calendar.record(day.getDate()).getId(), dto.getName(),
                                    dto.getInitials(), dto.getHabitTitle(), currentUser, day.getDate(), milestone, List.of()));
                        });
            }
            members.add(dto);
        }
        members.sort(Comparator.comparing(SquadMemberDTO::isCurrentUser).reversed().thenComparing(SquadMemberDTO::getName));
        squad.setMembers(members);
        squad.setActivity(activity.stream()
                .sorted(Comparator.comparing(SquadActivityDTO::getDate).reversed())
                .limit(MAX_ACTIVITY)
                .toList());
        addCheers(squad, group, mine, hidden);
        return squad;
    }

    private void addCheers(SquadDTO squad, GroupTable group, GroupMember mine, Set<UUID> hidden) {
        Set<UUID> memberIds = new HashSet<>();
        group.getMembers().forEach(member -> memberIds.add(member.getUser().getId()));
        memberIds.removeAll(hidden);
        Map<UUID, List<SquadActivityDTO.CheerDTO>> byActivity = new HashMap<>();
        for (Encouragement e : encouragementRepository.findAllByCheckInIdIn(squad.getActivity().stream().map(SquadActivityDTO::getId).toList())) {
            UserEntity sender = e.getSender();
            if (!memberIds.contains(sender.getId())) continue; // from another squad, or someone who has left
            byActivity.computeIfAbsent(e.getCheckIn().getId(), id -> new ArrayList<>())
                    .add(new SquadActivityDTO.CheerDTO(firstName(sender), sender.getId().equals(mine.getUser().getId()), e.getCheer()));
        }
        squad.getActivity().forEach(activity -> activity.setCheers(byActivity.getOrDefault(activity.getId(), List.of())));
    }

    /** Only members can see a squad; to anyone else it doesn't exist. */
    private GroupMember findMembership(String username, UUID groupId) {
        return groupMemberRepository.findFirstByGroupIdAndUserUsername(groupId, username)
                .orElseThrow(() -> ApiException.notFound("Group not found"));
    }

    private UUID parseId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Invalid group ID");
        }
    }

    private static String newInviteCode() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            if (i == 4) code.append('-');
            code.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    /** "LEARNING_EDUCATION" -> "Learning & education squad" */
    private static String squadName(HabitCategory category) {
        if (category == null || category == HabitCategory.GENERAL) return "Everyday habits squad";
        String joiner = category == HabitCategory.MENTAL_WELLNESS ? " " : " & ";
        String words = category.name().replace("_AND_", joiner).replace("_", joiner).toLowerCase(Locale.ROOT);
        return Character.toUpperCase(words.charAt(0)) + words.substring(1) + " squad";
    }

    /** Squads created earlier are stored as "LEARNING_EDUCATION SQUAD". */
    private static String displayName(GroupTable group) {
        String name = group.getName();
        return name == null || name.endsWith(" SQUAD") ? squadName(group.getHabitCategory()) : name;
    }

    private static String firstName(UserEntity user) {
        return user.getName().trim().split("\\s+")[0];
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


