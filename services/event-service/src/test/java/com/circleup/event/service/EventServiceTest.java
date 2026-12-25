package com.circleup.event.service;

import com.circleup.event.api.dto.CreateEventRequest;
import com.circleup.event.api.dto.EventResponse;
import com.circleup.event.api.dto.EventSummaryResponse;
import com.circleup.event.api.dto.RsvpRequest;
import com.circleup.event.api.dto.UpdateEventRequest;
import com.circleup.event.client.GroupMembershipClient;
import com.circleup.event.domain.EventStatus;
import com.circleup.event.domain.RsvpStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class EventServiceTest {

	@Autowired
	private EventService eventService;

	@Autowired
	private EventRsvpService eventRsvpService;

	@MockitoBean
	private GroupMembershipClient groupMembershipClient;

	@Test
	void createsListsUpdatesAndCancelsEventsAndEnforcesScheduleRules() {
		UUID groupId = UUID.randomUUID();
		UUID creator = UUID.randomUUID();
		UUID groupOwner = UUID.randomUUID();
		UUID otherMember = UUID.randomUUID();

		when(groupMembershipClient.isGroupMember(groupId, creator)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, groupOwner)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, otherMember)).thenReturn(true);
		when(groupMembershipClient.isGroupOwner(groupId, groupOwner)).thenReturn(true);
		when(groupMembershipClient.isGroupOwner(groupId, otherMember)).thenReturn(false);

		OffsetDateTime start = OffsetDateTime.now().plusDays(2);
		OffsetDateTime end = start.plusHours(3);
		OffsetDateTime deadline = start.minusHours(2);

		EventResponse created = eventService.createEvent(creator, new CreateEventRequest(
				groupId, "  Goa Meetup  ", "Dinner and beach", "Baga", start, end, deadline, 10
		));
		assertThat(created.title()).isEqualTo("Goa Meetup");
		assertThat(created.status()).isEqualTo(EventStatus.SCHEDULED);
		assertThat(created.createdByUserId()).isEqualTo(creator);

		List<EventSummaryResponse> groupEvents = eventService.getGroupEvents(otherMember, groupId);
		assertThat(groupEvents).hasSize(1);
		assertThat(groupEvents.get(0).id()).isEqualTo(created.id());

		// Non-creator / non-owner member cannot update or cancel
		UpdateEventRequest updateReq = new UpdateEventRequest(
				"Updated Title", "New desc", "Anjuna", start.plusHours(1), end.plusHours(1), deadline, 5
		);
		assertThatThrownBy(() -> eventService.updateEvent(otherMember, created.id(), updateReq))
				.isInstanceOf(EventAccessDeniedException.class);
		assertThatThrownBy(() -> eventService.cancelEvent(otherMember, created.id()))
				.isInstanceOf(EventAccessDeniedException.class);

		// Group OWNER can update
		EventResponse updated = eventService.updateEvent(groupOwner, created.id(), updateReq);
		assertThat(updated.title()).isEqualTo("Updated Title");
		assertThat(updated.location()).isEqualTo("Anjuna");

		// Creator can cancel; cancelling twice raises EventConflictException; updating cancelled fails
		EventResponse cancelled = eventService.cancelEvent(creator, created.id());
		assertThat(cancelled.status()).isEqualTo(EventStatus.CANCELLED);

		assertThatThrownBy(() -> eventService.cancelEvent(creator, created.id()))
				.isInstanceOf(EventConflictException.class);
		assertThatThrownBy(() -> eventService.updateEvent(creator, created.id(), updateReq))
				.isInstanceOf(EventRuleException.class);
	}

	@Test
	void validatesScheduleBoundsAndRejectsShrinkingCapacityBelowGoingCount() {
		UUID groupId = UUID.randomUUID();
		UUID creator = UUID.randomUUID();
		UUID attendee = UUID.randomUUID();

		when(groupMembershipClient.isGroupMember(groupId, creator)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, attendee)).thenReturn(true);

		OffsetDateTime past = OffsetDateTime.now().minusHours(1);
		OffsetDateTime future = OffsetDateTime.now().plusDays(1);

		assertThatThrownBy(() -> eventService.createEvent(creator, new CreateEventRequest(
				groupId, "Past Event", null, null, past, future, null, null
		))).isInstanceOf(EventRuleException.class);

		assertThatThrownBy(() -> eventService.createEvent(creator, new CreateEventRequest(
				groupId, "Bad End", null, null, future, future.minusMinutes(1), null, null
		))).isInstanceOf(EventRuleException.class);

		assertThatThrownBy(() -> eventService.createEvent(creator, new CreateEventRequest(
				groupId, "Bad Deadline", null, null, future, future.plusHours(2), future, null
		))).isInstanceOf(EventRuleException.class);

		EventResponse event = eventService.createEvent(creator, new CreateEventRequest(
				groupId, "Limited Event", null, null, future, future.plusHours(2), future.minusHours(1), 2
		));
		eventRsvpService.submitRsvp(creator, event.id(), new RsvpRequest(RsvpStatus.GOING));
		eventRsvpService.submitRsvp(attendee, event.id(), new RsvpRequest(RsvpStatus.GOING));

		assertThatThrownBy(() -> eventService.updateEvent(creator, event.id(), new UpdateEventRequest(
				"Limited Event", null, null, future, future.plusHours(2), future.minusHours(1), 1
		))).isInstanceOf(EventConflictException.class);
	}
}
