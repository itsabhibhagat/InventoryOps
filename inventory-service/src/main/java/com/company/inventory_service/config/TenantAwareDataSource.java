package com.company.inventory_service.config;

import com.company.inventory_service.tenant.TenantContext;
import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/**
 * Wraps the real {@link DataSource} so that every connection checked out of the pool has the
 * Postgres session GUC {@code app.org_id} set to the current request's tenant BEFORE any
 * application query runs on it. This is what makes the Row-Level Security policies in
 * V1__init_inventory_schema.sql (architecture doc Section 4, defense-in-depth layer #3) effective,
 * without requiring every service method to remember to set it.
 *
 * <p>Safe under connection pooling: a connection is (re)claimed from the pool exactly once per
 * transaction via {@code getConnection()}, and this override runs synchronously on every such call,
 * so a previous tenant's value can never be observed by the next transaction.
 */
public class TenantAwareDataSource extends DelegatingDataSource {

    public TenantAwareDataSource(DataSource targetDataSource) {
        super(targetDataSource);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return applyTenant(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return applyTenant(super.getConnection(username, password));
    }

    private Connection applyTenant(Connection connection) throws SQLException {
        UUID orgId = TenantContext.getOrganizationIdOrNull();
        String value = orgId == null ? "" : orgId.toString();
        try (Statement st = connection.createStatement()) {
            st.execute("SELECT set_config('app.org_id', '" + value + "', false)");
        }
        return connection;
    }
}
