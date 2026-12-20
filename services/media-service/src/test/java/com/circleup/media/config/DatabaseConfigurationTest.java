package com.circleup.media.config;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

@SpringBootTest
@ActiveProfiles("test")
class DatabaseConfigurationTest {

	@Autowired
	private DataSource dataSource;

	@Test
	void defaultDatasourceUrlUsesCircleupDatabaseAndMediaServiceSchema() throws Exception {
		StandardEnvironment env = new StandardEnvironment();
		env.getPropertySources().addLast(new ResourcePropertySource(new ClassPathResource("application.properties")));

		assertEquals(
				"jdbc:postgresql://localhost:5432/circleup_wxgv?currentSchema=media_service&sslmode=require",
				env.getProperty("spring.datasource.url")
		);
		assertEquals("media_service", env.getProperty("spring.jpa.properties.hibernate.default_schema"));
		assertEquals("validate", env.getProperty("spring.jpa.hibernate.ddl-auto"));
		assertEquals("media_service", env.getProperty("spring.flyway.default-schema"));
		assertEquals("media_service", env.getProperty("spring.flyway.schemas"));
		assertEquals("false", env.getProperty("spring.flyway.create-schemas"));
	}

	@Test
	void datasourceUrlSupportsDbNameEnvironmentOverride() throws Exception {
		StandardEnvironment env = new StandardEnvironment();
		env.getPropertySources().addFirst(new MapPropertySource("override", Map.of(
				"DB_HOST", "db.internal",
				"DB_PORT", "5433",
				"DB_NAME", "circleup_staging",
				"DB_SSL_MODE", "verify-full"
		)));
		env.getPropertySources().addLast(new ResourcePropertySource(new ClassPathResource("application.properties")));

		assertEquals(
				"jdbc:postgresql://db.internal:5433/circleup_staging?currentSchema=media_service&sslmode=verify-full",
				env.getProperty("spring.datasource.url")
		);
	}

	@Test
	void hikariConnectionPoolIsBoundedForSharedPostgres() {
		HikariDataSource hikari = assertInstanceOf(HikariDataSource.class, dataSource);

		assertEquals("media-service-hikari", hikari.getPoolName());
		assertEquals(5, hikari.getMaximumPoolSize());
		assertEquals(1, hikari.getMinimumIdle());
		assertEquals(10_000L, hikari.getConnectionTimeout());
		assertEquals(180_000L, hikari.getIdleTimeout());
		assertEquals(300_000L, hikari.getMaxLifetime());
		assertEquals(60_000L, hikari.getKeepaliveTime());
	}
}
