package com.circleup.event.service;

import com.circleup.event.api.dto.CreateEventRequest;
import com.circleup.event.api.dto.EventResponse;
import com.circleup.event.api.dto.EventRsvpResponse;
import com.circleup.event.api.dto.RsvpRequest;
import com.circleup.event.client.GroupMembershipClient;
import com.circleup.event.domain.Event;
import com.circleup.event.domain.RsvpStatus;
import com.circleup.event.repository.EventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class EventRsvpServiceTest {

	@Autowired
	private EventService eventService;

	@Autowired
	private EventRsvpService eventRsvpService;

	@Autowired
	private EventRepository eventRepository;

	@MockitoBean
	private GroupMembershipClient groupMembershipClient;

	@Test
	void supportsRsvpUpsertWithoutDuplicateRowsAndRejectsExpiredOrCancelledEvents() {
		UUID groupId = UUID.randomUUID();
		UUID creator = UUID.randomUUID();
		UUID member = UUID.randomUUID();

		when(groupMembershipClient.isGroupMember(groupId, creator)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, member)).thenReturn(true);

		OffsetDateTime start = OffsetDateTime.now().plusDays(1);
		EventResponse event = eventService.createEvent(creator, new CreateEventRequest(
				groupId, "Study Jam", null, "Library", start, start.plusHours(2), start.minusHours(1), 1
		));

		EventRsvpResponse going = eventRsvpService.submitRsvp(member, event.id(), new RsvpRequest(RsvpStatus.GOING));
		assertThat(going.status()).isEqualTo(RsvpStatus.GOING);

		// Same user updating existing GOING -> GOING must succeed even at maxAttendees = 1
		EventRsvpResponse sameAgain = eventRsvpService.submitRsvp(member, event.id(), new RsvpRequest(RsvpStatus.GOING));
		assertThat(sameAgain.id()).isEqualTo(going.id());

		// Switching GOING -> MAYBE frees capacity for creator, then member switching back fails
		eventRsvpService.submitRsvp(member, event.id(), new RsvpRequest(RsvpStatus.MAYBE));
		eventRsvpService.submitRsvp(creator, event.id(), new RsvpRequest(RsvpStatus.GOING));
		assertThatThrownBy(() -> eventRsvpService.submitRsvp(member, event.id(), new RsvpRequest(RsvpStatus.GOING)))
				.isInstanceOf(EventConflictException.class);

		assertThat(eventRsvpService.getEventRsvps(creator, event.id())).hasSize(2);
		assertThat(eventRsvpService.getMyRsvp(member, event.id()).status()).isEqualTo(RsvpStatus.MAYBE);

		// Cancelled event blocks new RSVPs
		eventService.cancelEvent(creator, event.id());
		assertThatThrownBy(() -> eventRsvpService.submitRsvp(member, event.id(), new RsvpRequest(RsvpStatus.NOT_GOING)))
				.isInstanceOf(EventRuleException.class);

		// Past RSVP deadline blocks RSVPs
		Event pastDeadlineEvent = new Event(
				UUID.randomUUID(),
				groupId,
				"Past Deadline",
				null,
				null,
				start,
				start.plusHours(1),
				OffsetDateTime.now().minusMinutes(5),
				5,
				creator,
				OffsetDateTime.now(),
				OffsetDateTime.now()
		);
		eventRepository.save(pastDeadlineEvent);
		assertThatThrownBy(() -> eventRsvpService.submitRsvp(member, pastDeadlineEvent.getId(), new RsvpRequest(RsvpStatus.GOING)))
				.isInstanceOf(EventRuleException.class);
	}

	@Test
	void preventsConcurrentGoingRsvpsFromExceedingMaxAttendees() throws Exception {
		UUID groupId = UUID.randomUUID();
		UUID creator = UUID.randomUUID();
		when(groupMembershipClient.isGroupMember(eq(groupId), org.mockito.ArgumentMatchers.any(UUID.class)))
				.thenReturn(true);

		OffsetDateTime start = OffsetDateTime.now().plusDays(1);
		EventResponse event = eventService.createEvent(creator, new CreateEventRequest(
				groupId, "Single Seat Event", null, "Room 1", start, start.plusHours(1), null, 1
		));

		int threadCount = 6;
		ExecutorService executor = Executors.newFixedThreadPool(threadCount);
		CountDownLatch ready = new CountDownLatch(threadCount);
		CountDownLatch startLatch = new CountDownLatch(1);
		List<Future<Boolean>> futures = new ArrayList<>();
		List<Throwable> conflicts = Collections.synchronizedList(new ArrayList<>());

		try {
			for (int i = 0; i < threadCount; i++) {
				UUID user = UUID.randomUUID();
				futures.add(executor.submit(() -> {
					ready.countDown();
					startLatch.await(5, TimeUnit.SECONDS);
					try {
						eventRsvpService.submitRsvp(user, event.id(), new RsvpRequest(RsvpStatus.GOING));
						return true;
					} catch (EventConflictException ex) {
						conflicts.add(ex);
						return false;
					}
				}));
			}

			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			startLatch.countDown();

			int succeeded = 0;
			for (Future<Boolean> future : futures) {
				if (Boolean.TRUE.equals(future.get(15, TimeUnit.SECONDS))) {
					succeeded++;
				}
			}

			assertThat(succeeded).isEqualTo(1);
			assertThat(conflicts).hasSize(threadCount - 1);
		} finally {
			executor.shutdownNow();
		}
	}
}
