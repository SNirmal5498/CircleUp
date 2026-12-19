package com.circleup.media.client;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupMembershipClientProfileTest {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(PendingGroupMembershipClient.class, LocalDevGroupMembershipClient.class);

	@Test
	void defaultProfileUsesFailClosedPendingClient() {
		contextRunner.run(context -> {
			assertThat(context).hasSingleBean(GroupMembershipClient.class);
			assertThat(context).hasSingleBean(PendingGroupMembershipClient.class);
			assertThat(context).doesNotHaveBean(LocalDevGroupMembershipClient.class);

			GroupMembershipClient client = context.getBean(GroupMembershipClient.class);
			assertThrows(GroupMembershipUnavailableException.class,
					() -> client.isGroupMember(UUID.randomUUID(), UUID.randomUUID()));
		});
	}

	@Test
	void nonLocalDevProfilesDoNotActivateLocalDevClient() {
		contextRunner.withPropertyValues("spring.profiles.active=prod").run(context -> {
			assertThat(context).hasSingleBean(GroupMembershipClient.class);
			assertThat(context).hasSingleBean(PendingGroupMembershipClient.class);
			assertThat(context).doesNotHaveBean(LocalDevGroupMembershipClient.class);
		});
	}

	@Test
	void localDevProfileActivatesTestOnlyMembershipClient() {
		contextRunner.withPropertyValues("spring.profiles.active=local-dev").run(context -> {
			assertThat(context).hasSingleBean(GroupMembershipClient.class);
			assertThat(context).hasSingleBean(LocalDevGroupMembershipClient.class);
			assertThat(context).doesNotHaveBean(PendingGroupMembershipClient.class);

			GroupMembershipClient client = context.getBean(GroupMembershipClient.class);
			assertTrue(client.isGroupMember(UUID.randomUUID(), UUID.randomUUID()));
		});
	}
}
