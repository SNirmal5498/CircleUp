package com.circleup.group_service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the Group Service. Component scanning starts from this
 * package and covers controller, dto, entity, exception, repository, service
 * and web subpackages.
 */
@SpringBootApplication
public class GroupServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(GroupServiceApplication.class, args);
    }
}
