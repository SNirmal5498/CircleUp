package com.circleup.user_service.controller;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserResponseDTO;
import com.circleup.user_service.dto.UserUpdateRequestDTO;
import com.circleup.user_service.service.UserService;

/**
 * HTTP boundary for user profiles.
 *
 * Endpoints:
 *   POST /api/users                create a profile (201)
 *   GET  /api/users/{userId}       read a profile (200)
 *   PUT  /api/users/{userId}        update a profile (200)
 *
 * The controller only wires HTTP to the service; business rules and DTO/entity
 * mapping happen in UserService. JPA entities are never returned.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    public ResponseEntity<UserResponseDTO> createUser(
            @Valid @RequestBody UserCreateRequestDTO request) {
        UserResponseDTO created = userService.createUser(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{userId}")
    public UserResponseDTO getUserById(@PathVariable String userId) {
        return userService.getUserById(userId);
    }

    @PutMapping("/{userId}")
    public UserResponseDTO updateUser(@PathVariable String userId,
            @Valid @RequestBody UserUpdateRequestDTO request) {
        return userService.updateUser(userId, request);
    }
}
