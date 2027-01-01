package com.tastyhouse.batch.integration.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import com.tastyhouse.application.crawling.bbq.port.out.BbqMenuPort;
import com.tastyhouse.application.file.port.out.FileStoragePort;
import com.tastyhouse.application.grade.port.in.SettleMemberGradesUseCase;
import com.tastyhouse.application.payment.port.out.PgPaymentGatewayPort;
import com.tastyhouse.application.rank.port.in.AggregateRanksUseCase;
import com.tastyhouse.application.region.port.in.SynchronizeAdminDongsUseCase;
import com.tastyhouse.application.reviewblind.port.in.ExpireBlindedReviewsUseCase;
import com.tastyhouse.application.search.port.in.AggregatePopularKeywordsUseCase;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.reset;

@Tag("integration")
@SpringBootTest
@ActiveProfiles("integration")
public abstract class IntegrationTestSupport {

    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));

    static {
        MYSQL.start();
    }

    @MockBean
    protected FileStoragePort fileStoragePort;

    @MockBean
    protected PgPaymentGatewayPort pgPaymentGatewayPort;

    @MockBean
    protected BbqMenuPort bbqMenuPort;

    @MockBean
    private AggregateRanksUseCase aggregateRanksUseCase;

    @MockBean
    private SettleMemberGradesUseCase settleMemberGradesUseCase;

    @MockBean
    private AggregatePopularKeywordsUseCase aggregatePopularKeywordsUseCase;

    @MockBean
    private ExpireBlindedReviewsUseCase expireBlindedReviewsUseCase;

    @MockBean
    private SynchronizeAdminDongsUseCase synchronizeAdminDongsUseCase;

    @Autowired
    protected JdbcTemplate jdbc;

    protected IntegrationFixtures fixtures;

    @BeforeEach
    protected void resetIntegrationState() {
        fixtures = new IntegrationFixtures(jdbc);
        fixtures.cleanUp();
        reset(pgPaymentGatewayPort, fileStoragePort, bbqMenuPort);
        given(pgPaymentGatewayPort.supports(any())).willReturn(true);
    }

    protected Connection openAppUserConnection() throws SQLException {
        return DriverManager.getConnection(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
    }

    protected Connection openRootConnection() throws SQLException {
        return DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
    }
}
