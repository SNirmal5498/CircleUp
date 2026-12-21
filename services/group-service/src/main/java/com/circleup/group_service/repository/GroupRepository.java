package com.circleup.group_service.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.circleup.group_service.entity.Group;

import jakarta.persistence.LockModeType;

/** Data access for the groups table. */
public interface GroupRepository extends JpaRepository<Group, String> {

    /**
     * Serializes concurrent ownership mutations (demote, remove, leave, archive) per group
     * so the last-OWNER invariant cannot be violated under READ COMMITTED isolation.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM Group g WHERE g.groupId = :groupId")
    Optional<Group> findByIdForUpdate(@Param("groupId") String groupId);
}
