package com.company.inventory_service;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Self-contained on purpose: this test spins up its own Postgres via Testcontainers rather than
 * relying on {@code docker compose up} already having been run against the hardcoded
 * {@code application.yml} defaults. Previously it didn't, which meant "context fails to load" every
 * time this ran before Compose was up, after a stale/wiped volume, or in CI with no Compose step —
 * same class of problem {@code TenantIsolationIT} was built to avoid (see that class's Javadoc).
 *
 * <p>Still needs a working Docker daemon, same as {@code TenantIsolationIT} — but never needs a
 * separately-running Postgres/Kafka, so "docker compose up -d" being forgotten or stale can't cause
 * this specific failure anymore.
 */
@SpringBootTest
@Testcontainers
class InventoryServiceApplicationTests {

	@Container
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

	@DynamicPropertySource
	static void datasourceProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
		registry.add("spring.flyway.url", postgres::getJdbcUrl);
		registry.add("spring.flyway.user", postgres::getUsername);
		registry.add("spring.flyway.password", postgres::getPassword);
		registry.add("app.auth-service.dev-assume-enabled", () -> "true");
	}

	@Test
	void contextLoads() {
	}

}
