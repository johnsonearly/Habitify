package com.johnson.habit.repository;

import com.johnson.habit.entity.GroupMember;
import com.johnson.habit.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GroupMemberRepository extends JpaRepository<GroupMember, UUID> {
    List<GroupMember> findAllByUser(UserEntity user);

    Optional<GroupMember> findByIdAndGroupId(UUID id, UUID groupId);

    Optional<GroupMember> findFirstByGroupIdAndUserUsername(UUID groupId, String username);
}
