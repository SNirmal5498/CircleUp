package com.circleup.media.config;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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

	@Value("${spring.flyway.enabled}")
	private boolean flywayEnabled;

	@Test
	void flywayIsScopedToMediaServiceSchemaAndCreatesHistoryTableThere() throws Exception {
		assertTrue(flywayEnabled);
		assertNotNull(flyway);
		assertEquals("media_service", flyway.getConfiguration().getDefaultSchema());
		assertTrue(Arrays.asList(flyway.getConfiguration().getSchemas()).contains("media_service"));
		assertTrue(flyway.getConfiguration().isCreateSchemas());

		try (Connection connection = dataSource.getConnection();
			 ResultSet rs = connection.getMetaData().getTables(null, "media_service", "flyway_schema_history", null)) {
			assertTrue(rs.next(), "Expected flyway_schema_history table in 'media_service' schema");
		}
	}

	@Test
	void jpaUsesMediaServiceDefaultSchemaWithValidateDdlAuto() {
		Object defaultSchema = entityManagerFactory.getProperties().get("hibernate.default_schema");
		Object hbm2ddlAuto = entityManagerFactory.getProperties().get("hibernate.hbm2ddl.auto");

		assertEquals("media_service", defaultSchema);
		assertEquals("validate", hbm2ddlAuto);
	}
}
