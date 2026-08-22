package com.company.inventory_service.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.PostgreSQLContainer;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The mandatory tenant-isolation test the architecture doc calls for as a required CI gate
 * (Section 38): "seed two organizations, authenticate as Org A, attempt to read/write Org B's
 * resource by ID, and assert 404/no leakage." This is the one that was missing entirely before.
 *
 * <p>Runs against a real Postgres via Testcontainers — not mocks — specifically so the
 * Row-Level-Security policies and repository-layer org filtering are exercised together, the way
 * they actually run in production. Requires a working Docker daemon to run (not part of the default
 * fast unit-test loop; run explicitly with {@code ./mvnw test} or a CI job that has Docker).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Testcontainers
class TenantIsolationIT {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        // Single connection for both the app's runtime datasource and Flyway's migration
        // connection in this test — unlike the real deployment (see docker/postgres-init and
        // application.yml's flyway.* comments), this container only has the one default user.
        // That means Row-Level Security's "app connects as a non-owner role" precondition doesn't
        // hold here, so RLS itself isn't what's under test — the repository-layer explicit
        // organization_id filtering is, which is exercised identically either way.
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.url", postgres::getJdbcUrl);
        registry.add("spring.flyway.user", postgres::getUsername);
        registry.add("spring.flyway.password", postgres::getPassword);
        // Auth Service isn't running in this test either; this test is about tenant isolation, not
        // the service-enabled gate, so opt into the same escape hatch the "local" profile uses.
        registry.add("app.auth-service.dev-assume-enabled", () -> "true");
    }

    @Autowired
    private MockMvc mockMvc;

    private final JsonMapper json = new JsonMapper();

    @Test
    void productCreatedByOneOrg_isInvisibleToAnother_andReturns404NotForbidden() throws Exception {
        UUID orgA = UUID.randomUUID();
        UUID orgB = UUID.randomUUID();
        UUID user = UUID.randomUUID();

        String createBody = """
                {"sku":"SKU-ISOLATION-TEST","name":"Isolation Test Product","type":"GOODS",
                 "isBatchTracked":false,"isExpiryTracked":false}""";

        String response = mockMvc.perform(post("/api/v1/inventory/products")
                        .header("X-Org-Id", orgA.toString())
                        .header("X-User-Id", user.toString())
                        .header("X-Permissions", "inventory.view,inventory.create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String productId = json.readTree(response).get("id").asText();

        // Org A can read its own product.
        mockMvc.perform(get("/api/v1/inventory/products/" + productId)
                        .header("X-Org-Id", orgA.toString())
                        .header("X-User-Id", user.toString())
                        .header("X-Permissions", "inventory.view"))
                .andExpect(status().isOk());

        // Org B, given the exact same product id, gets 404 — not 403, not the resource, no leakage
        // of "this id exists in some other org" (architecture doc Section 35).
        mockMvc.perform(get("/api/v1/inventory/products/" + productId)
                        .header("X-Org-Id", orgB.toString())
                        .header("X-User-Id", user.toString())
                        .header("X-Permissions", "inventory.view"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("TENANT_MISMATCH"));

        // And Org B's own product list is empty, not an error and not Org A's data.
        mockMvc.perform(get("/api/v1/inventory/products")
                        .header("X-Org-Id", orgB.toString())
                        .header("X-User-Id", user.toString())
                        .header("X-Permissions", "inventory.view"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void missingTenantHeaders_isRejectedBeforeReachingAnyBusinessLogic() throws Exception {
        mockMvc.perform(get("/api/v1/inventory/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void locationOutsideCallersScope_isRejectedOnStockMovement() throws Exception {
        UUID org = UUID.randomUUID();
        UUID user = UUID.randomUUID();

        String createLocation = "{\"type\":\"WAREHOUSE\",\"name\":\"Scope Test Warehouse\"}";
        String locationResponse = mockMvc.perform(post("/api/v1/inventory/locations")
                        .header("X-Org-Id", org.toString())
                        .header("X-User-Id", user.toString())
                        .header("X-Permissions", "inventory.view,inventory.create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createLocation))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String locationId = json.readTree(locationResponse).get("id").asText();

        String createProduct = """
                {"sku":"SKU-SCOPE-TEST","name":"Scope Test Product","type":"GOODS",
                 "isBatchTracked":false,"isExpiryTracked":false}""";
        String productResponse = mockMvc.perform(post("/api/v1/inventory/products")
                        .header("X-Org-Id", org.toString())
                        .header("X-User-Id", user.toString())
                        .header("X-Permissions", "inventory.view,inventory.create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createProduct))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String productId = json.readTree(productResponse).get("id").asText();

        // A user scoped to a DIFFERENT location (never this warehouse) tries to stock-in here.
        String stockInBody = "{\"productId\":\"" + productId + "\",\"locationId\":\"" + locationId
                + "\",\"qty\":10,\"unitCost\":1.00}";
        mockMvc.perform(post("/api/v1/inventory/stock-in")
                        .header("X-Org-Id", org.toString())
                        .header("X-User-Id", user.toString())
                        .header("X-Permissions", "inventory.view,inventory.create,inventory.stock_in")
                        .header("X-Location-Scope", UUID.randomUUID().toString()) // some OTHER location only
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(stockInBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN_PERMISSION"));
    }
}
