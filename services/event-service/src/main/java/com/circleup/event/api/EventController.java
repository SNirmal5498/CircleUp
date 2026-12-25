package com.circleup.event.api;

import com.circleup.event.api.dto.CreateEventRequest;
import com.circleup.event.api.dto.EventResponse;
import com.circleup.event.api.dto.EventRsvpResponse;
import com.circleup.event.api.dto.EventSummaryResponse;
import com.circleup.event.api.dto.RsvpRequest;
import com.circleup.event.api.dto.UpdateEventRequest;
import com.circleup.event.security.AuthenticatedUserSupport;
import com.circleup.event.service.EventRsvpService;
import com.circleup.event.service.EventService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for group events and RSVPs.
 */
@RestController
@RequestMapping("/api/events")
public class EventController {

	private final EventService eventService;
	private final EventRsvpService eventRsvpService;

	public EventController(EventService eventService, EventRsvpService eventRsvpService) {
		this.eventService = eventService;
		this.eventRsvpService = eventRsvpService;
	}

	@PostMapping
	public ResponseEntity<EventResponse> createEvent(
			@Valid @RequestBody CreateEventRequest request,
			Authentication authentication) {
		UUID actorUserId = AuthenticatedUserSupport.requireUserId(authentication);
		return ResponseEntity
				.status(HttpStatus.CREATED)
				.body(eventService.createEvent(actorUserId, request));
	}

	@GetMapping("/group/{groupId}")
	public ResponseEntity<List<EventSummaryResponse>> getGroupEvents(
			@PathVariable UUID groupId,
			Authentication authentication) {
		UUID actorUserId = AuthenticatedUserSupport.requireUserId(authentication);
		return ResponseEntity.ok(eventService.getGroupEvents(actorUserId, groupId));
	}

	@GetMapping("/{eventId}")
	public ResponseEntity<EventResponse> getEvent(
			@PathVariable UUID eventId,
			Authentication authentication) {
		UUID actorUserId = AuthenticatedUserSupport.requireUserId(authentication);
		return ResponseEntity.ok(eventService.getEvent(actorUserId, eventId));
	}

	@PutMapping("/{eventId}")
	public ResponseEntity<EventResponse> updateEvent(
			@PathVariable UUID eventId,
			@Valid @RequestBody UpdateEventRequest request,
			Authentication authentication) {
		UUID actorUserId = AuthenticatedUserSupport.requireUserId(authentication);
		return ResponseEntity.ok(eventService.updateEvent(actorUserId, eventId, request));
	}

	@DeleteMapping("/{eventId}")
	public ResponseEntity<EventResponse> cancelEvent(
			@PathVariable UUID eventId,
			Authentication authentication) {
		UUID actorUserId = AuthenticatedUserSupport.requireUserId(authentication);
		return ResponseEntity.ok(eventService.cancelEvent(actorUserId, eventId));
	}

	@PostMapping("/{eventId}/rsvps")
	public ResponseEntity<EventRsvpResponse> submitRsvp(
			@PathVariable UUID eventId,
			@Valid @RequestBody RsvpRequest request,
			Authentication authentication) {
		UUID actorUserId = AuthenticatedUserSupport.requireUserId(authentication);
		return ResponseEntity.ok(eventRsvpService.submitRsvp(actorUserId, eventId, request));
	}

	@GetMapping("/{eventId}/rsvps")
	public ResponseEntity<List<EventRsvpResponse>> getEventRsvps(
			@PathVariable UUID eventId,
			Authentication authentication) {
		UUID actorUserId = AuthenticatedUserSupport.requireUserId(authentication);
		return ResponseEntity.ok(eventRsvpService.getEventRsvps(actorUserId, eventId));
	}

	@GetMapping("/{eventId}/rsvps/me")
	public ResponseEntity<EventRsvpResponse> getMyRsvp(
			@PathVariable UUID eventId,
			Authentication authentication) {
		UUID actorUserId = AuthenticatedUserSupport.requireUserId(authentication);
		return ResponseEntity.ok(eventRsvpService.getMyRsvp(actorUserId, eventId));
	}
}
