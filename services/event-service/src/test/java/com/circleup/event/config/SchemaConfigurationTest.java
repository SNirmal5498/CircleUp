package com.circleup.event.config;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class SchemaConfigurationTest {

	@Autowired
	private Flyway flyway;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@Test
	void flywayIsScopedToEventServiceSchemaAndCreatesHistoryTableThere() throws Exception {
		assertEquals("event_service", flyway.getConfiguration().getDefaultSchema());
		assertTrue(Arrays.asList(flyway.getConfiguration().getSchemas()).contains("event_service"));

		try (Connection connection = dataSource.getConnection();
			 ResultSet rs = connection.getMetaData().getTables(null, "event_service", "flyway_schema_history", null)) {
			assertTrue(rs.next(), "Expected flyway_schema_history table in 'event_service' schema");
		}
	}

	@Test
	void jpaUsesEventServiceDefaultSchemaWithValidateDdlAuto() {
		Object defaultSchema = entityManagerFactory.getProperties().get("hibernate.default_schema");
		Object hbm2ddlAuto = entityManagerFactory.getProperties().get("hibernate.hbm2ddl.auto");

		assertEquals("event_service", defaultSchema);
		assertEquals("validate", hbm2ddlAuto);
	}
}
