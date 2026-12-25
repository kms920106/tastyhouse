package com.tastyhouse.adminapi.integration.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import com.tastyhouse.application.auth.token.AdminJwtTokenProvider;
import com.tastyhouse.application.file.port.out.FileStoragePort;
import com.tastyhouse.application.payment.port.out.PgPaymentGatewayPort;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.reset;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
public abstract class IntegrationTestSupport {

    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7")).withExposedPorts(6379);

    static {
        MYSQL.start();
        REDIS.start();
    }

    @MockBean
    protected FileStoragePort fileStoragePort;

    @MockBean
    protected PgPaymentGatewayPort pgPaymentGatewayPort;

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @Autowired
    private AdminJwtTokenProvider adminJwtTokenProvider;

    @Value("${admin.seed.username}")
    private String seedUsername;

    protected IntegrationFixtures fixtures;

    protected AccessTokenIssuer tokens;

    @BeforeEach
    protected void resetIntegrationState() {
        fixtures = new IntegrationFixtures(jdbc, seedUsername);
        tokens = new AccessTokenIssuer(adminJwtTokenProvider);
        fixtures.cleanUp();
        reset(pgPaymentGatewayPort, fileStoragePort);
        given(pgPaymentGatewayPort.supports(any())).willReturn(true);
    }

    protected Connection openAppUserConnection() throws SQLException {
        return DriverManager.getConnection(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
    }

    protected Connection openRootConnection() throws SQLException {
        return DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
    }
}
