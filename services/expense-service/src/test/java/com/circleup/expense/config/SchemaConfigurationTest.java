package com.circleup.expense.config;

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
	void flywayIsScopedToExpenseServiceSchemaAndCreatesHistoryTableThere() throws Exception {
		assertEquals("expense_service", flyway.getConfiguration().getDefaultSchema());
		assertTrue(Arrays.asList(flyway.getConfiguration().getSchemas()).contains("expense_service"));

		try (Connection connection = dataSource.getConnection();
			 ResultSet rs = connection.getMetaData().getTables(null, "expense_service", "flyway_schema_history", null)) {
			assertTrue(rs.next(), "Expected flyway_schema_history table in 'expense_service' schema");
		}
	}

	@Test
	void jpaUsesExpenseServiceDefaultSchemaWithValidateDdlAuto() {
		Object defaultSchema = entityManagerFactory.getProperties().get("hibernate.default_schema");
		Object hbm2ddlAuto = entityManagerFactory.getProperties().get("hibernate.hbm2ddl.auto");

		assertEquals("expense_service", defaultSchema);
		assertEquals("validate", hbm2ddlAuto);
	}
}
