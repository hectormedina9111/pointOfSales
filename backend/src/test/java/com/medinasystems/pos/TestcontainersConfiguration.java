package com.medinasystems.pos;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Starts a real PostgreSQL container for integration tests. Spring Boot wires
 * the datasource to it through {@link ServiceConnection}.
 *
 * <p>A second node started by hand inside a test (see DownstreamReplicationIT) scans this class too, because only
 * {@code @SpringBootTest} contexts skip test configurations. That node brings its own database and sets
 * {@value #OWN_DATABASE} to true, so this container is not created for it.
 */
@TestConfiguration(proxyBeanMethods = false)
@ConditionalOnProperty(name = TestcontainersConfiguration.OWN_DATABASE, havingValue = "false", matchIfMissing = true)
public class TestcontainersConfiguration {

    /** Set to true by a node that is given its own database. */
    public static final String OWN_DATABASE = "pos.test.own-database";

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:17-alpine");
    }
}
