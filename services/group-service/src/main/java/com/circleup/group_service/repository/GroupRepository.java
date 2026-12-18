package com.circleup.group_service.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.circleup.group_service.entity.Group;

/** Data access for the groups table. */
public interface GroupRepository extends JpaRepository<Group, String> {
}
