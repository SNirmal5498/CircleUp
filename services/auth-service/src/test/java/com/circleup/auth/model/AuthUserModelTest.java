package com.circleup.auth.model;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthUserModelTest {

	@Test
	void platformRoleContainsExpectedExactValues() {
		assertEquals(
				List.of(PlatformRole.ROLE_USER, PlatformRole.ROLE_ADMIN),
				List.of(PlatformRole.values())
		);
	}

	@Test
	void authUserIsMappedToUsersTableInAuthSchemaWithStringRoleAndUuidId() throws NoSuchFieldException {
		Table table = AuthUser.class.getAnnotation(Table.class);
		assertNotNull(table);
		assertEquals("users", table.name());
		assertEquals("auth", table.schema());

		Field idField = AuthUser.class.getDeclaredField("id");
		GeneratedValue generatedValue = idField.getAnnotation(GeneratedValue.class);
		assertNotNull(generatedValue);
		assertEquals(GenerationType.UUID, generatedValue.strategy());

		Field emailField = AuthUser.class.getDeclaredField("email");
		Column emailColumn = emailField.getAnnotation(Column.class);
		assertNotNull(emailColumn);
		assertTrue(emailColumn.unique());
		assertFalse(emailColumn.nullable());
		assertEquals(255, emailColumn.length());

		Field passwordHashField = AuthUser.class.getDeclaredField("passwordHash");
		Column passwordColumn = passwordHashField.getAnnotation(Column.class);
		assertNotNull(passwordColumn);
		assertEquals("password_hash", passwordColumn.name());
		assertFalse(passwordColumn.nullable());
		assertEquals(255, passwordColumn.length());

		Field roleField = AuthUser.class.getDeclaredField("role");
		Enumerated enumerated = roleField.getAnnotation(Enumerated.class);
		assertNotNull(enumerated);
		assertEquals(EnumType.STRING, enumerated.value());
	}

	@Test
	void lifecycleCallbacksInitializeTimestampsAndToStringExcludesPasswordHash() throws InterruptedException {
		AuthUser user = new AuthUser("member@circleup.local", "$2a$10$secretHashValue", null);

		assertTrue(user.isEnabled());
		assertEquals(PlatformRole.ROLE_USER, user.getRole());

		user.onCreate();
		Instant created = user.getCreatedAt();
		Instant initialUpdated = user.getUpdatedAt();
		assertNotNull(created);
		assertNotNull(initialUpdated);

		Thread.sleep(5);
		user.onUpdate();
		assertEquals(created, user.getCreatedAt());
		assertTrue(!user.getUpdatedAt().isBefore(initialUpdated));

		String rendered = user.toString();
		assertFalse(rendered.contains("secretHashValue"));
		assertFalse(rendered.contains("passwordHash"));
	}
}
