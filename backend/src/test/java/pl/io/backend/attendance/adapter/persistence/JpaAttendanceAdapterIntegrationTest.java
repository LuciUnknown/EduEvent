package pl.io.backend.attendance.adapter.persistence;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pl.io.backend.attendance.adapter.persistence.entity.AttendanceRecordEntity;
import pl.io.backend.attendance.adapter.persistence.entity.ConfirmationAccessEntity;
import pl.io.backend.attendance.adapter.persistence.repository.AttendanceDayRepository;
import pl.io.backend.attendance.adapter.persistence.repository.AttendanceRecordRepository;
import pl.io.backend.attendance.adapter.persistence.repository.AttendanceRepository;
import pl.io.backend.attendance.adapter.persistence.repository.AttendanceTagRepository;
import pl.io.backend.attendance.adapter.persistence.repository.ConfirmationAccessRepository;
import pl.io.backend.attendance.api.AttendanceQueries;
import pl.io.backend.attendance.api.dto.AttendanceDayDto;
import pl.io.backend.attendance.api.dto.AttendanceEntryDto;
import pl.io.backend.attendance.api.dto.AttendanceHistoryDayDto;
import pl.io.backend.attendance.api.dto.AttendanceTagDto;
import pl.io.backend.attendance.application.AttendanceService;
import pl.io.backend.attendance.application.port.EventProviderInt;
import pl.io.backend.attendance.application.port.IdentityProvider;
import pl.io.backend.attendance.application.port.RegistrationProvider;
import pl.io.backend.attendance.application.port.model.Actor;
import pl.io.backend.attendance.application.port.model.Event;
import pl.io.backend.attendance.application.port.model.Participant;
import pl.io.backend.attendance.application.port.model.Role;
import pl.io.backend.attendance.domain.AttendanceMethod;
import pl.io.backend.attendance.domain.AttendanceStatus;

import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
class JpaAttendanceAdapterIntegrationTest {
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    // An explicitly provided disposable database also permits these tests on hosts without Docker.
    @BeforeAll static void startDatabase() {
        if (System.getProperty("attendance.test.database-url") == null) {
            assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker or attendance.test.database-url required");
            POSTGRES.start();
        }
    }
    @AfterAll static void stopDatabase() {
        if (POSTGRES.isRunning()) POSTGRES.stop();
    }
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getProperty("attendance.test.database-url", POSTGRES.isRunning() ? POSTGRES.getJdbcUrl() : ""));
        registry.add("spring.datasource.username", () -> System.getProperty("attendance.test.database-user", POSTGRES.isRunning() ? POSTGRES.getUsername() : "postgres"));
        registry.add("spring.datasource.password", () -> System.getProperty("attendance.test.database-password", POSTGRES.isRunning() ? POSTGRES.getPassword() : ""));
    }
    @Autowired AttendanceService service;
    @Autowired pl.io.backend.attendance.application.port.AttendancePersistence store;
    @Autowired AttendanceQueries queries;
    @Autowired AttendanceRepository contexts;
    @Autowired AttendanceDayRepository days;
    @Autowired AttendanceRecordRepository records;
    @Autowired ConfirmationAccessRepository accesses;
    @Autowired AttendanceTagRepository tags;
    @Autowired PlatformTransactionManager transactions;
    @MockitoBean IdentityProvider identity;
    @MockitoBean
    EventProviderInt events;
    @MockitoBean RegistrationProvider registrations;
    @MockitoBean Clock clock;
    final UUID eventId = UUID.randomUUID();
    final UUID userId = UUID.randomUUID();
    final UUID organizerId = UUID.randomUUID();
    final Instant now = Instant.parse("2026-12-03T11:00:00Z");
    final LocalDate date = LocalDate.of(2026,12,3);

    @BeforeEach void prepare() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            records.deleteAll();
            records.flush();
            accesses.deleteAllInBatch();
            days.deleteAllInBatch();
            tags.deleteAllInBatch();
            contexts.deleteAllInBatch();
        });
        when(clock.instant()).thenReturn(now);
        when(identity.currentActor()).thenReturn(new Actor(organizerId, Role.ORGANIZER));
        when(events.get(eventId)).thenReturn(new Event(eventId,organizerId,now.minusSeconds(7200),now.plusSeconds(7200),false));
        when(registrations.mainList(eventId)).thenReturn(List.of(new Participant(userId,"Anna")));
        when(registrations.historicalMainList(eventId,date)).thenReturn(List.of(new Participant(userId,"Anna")));
        when(registrations.historicalEventIds(userId)).thenReturn(List.of(eventId));
    }
    void configure() {
        service.configure(eventId,date,Set.of(AttendanceMethod.MANUAL,AttendanceMethod.QR,AttendanceMethod.FORM),now.minusSeconds(3600),now.plusSeconds(3600));
    }
    @Test void concurrentConfirmationsPreserveOneRecordAndOriginalTime() throws Exception {
        configure();
        var access = service.issueAccess(eventId,date,AttendanceMethod.QR,now.plusSeconds(120));
        when(identity.currentActor()).thenReturn(new Actor(userId,Role.USER));
        try (var pool = Executors.newFixedThreadPool(4)) {
            List<Callable<AttendanceHistoryDayDto>> calls = java.util.stream.IntStream.range(0,8)
                    .mapToObj(i -> (Callable<AttendanceHistoryDayDto>) () -> service.confirm(access.token())).toList();
            for (Future<AttendanceHistoryDayDto> result : pool.invokeAll(calls)) assertThat(result.get().confirmedAt()).isEqualTo(now);
        }
        assertThat(records.count()).isEqualTo(1L);
        assertThat(store.record(store.day(eventId,date).orElseThrow().id(),userId))
                .hasValueSatisfying(r -> assertThat(r.confirmedAt()).isEqualTo(now));
    }
    @Test void metadataTagsAndCancellationSurviveRoundTrip() {
        configure();
        service.confirmManual(eventId,date,userId);
        service.note(eventId,date,userId,"Polskie znaki: za\u017c\u00f3\u0142\u0107");
        AttendanceTagDto tag = service.createTag(eventId,"Wolontariusz");
        assertThat(service.assignTags(eventId,date,userId,List.of(tag.id())).tags()).containsExactly("Wolontariusz");
        AttendanceEntryDto cancelled = service.cancel(eventId,date,userId);
        assertThat(cancelled.confirmedAt()).isEqualTo(now);
        assertThat(cancelled.cancelledAt()).isEqualTo(now);
        assertThat(cancelled.cancelledBy()).isEqualTo(organizerId);
        assertThat(cancelled.status()).isEqualTo(AttendanceStatus.PENDING);
        assertThat(cancelled.note()).contains("Polskie znaki");
    }
    @Test void tokenRotationAndReconfigurationInvalidateOldTokens() {
        configure();
        var old = service.issueAccess(eventId,date,AttendanceMethod.QR,now.plusSeconds(120));
        var current = service.issueAccess(eventId,date,AttendanceMethod.QR,now.plusSeconds(120));
        assertThatThrownBy(() -> service.confirm(old.token())).hasMessageContaining("unavailable");
        assertThat(service.preview(current.token()).method()).isEqualTo(AttendanceMethod.QR);
        configure();
        assertThatThrownBy(() -> service.preview(current.token())).hasMessageContaining("unavailable");
        assertThat(accesses.findAll().stream().map(ConfirmationAccessEntity::getTokenHash).toList())
                .allSatisfy(hash -> assertThat(hash).hasSize(64).isNotEqualTo(old.token()));
    }
    @Test void transactionRollbackRemovesDaysAndRecordsButKeepsEmptyContext() {
        TransactionTemplate tx = new TransactionTemplate(transactions);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            configure();
            service.confirmManual(eventId,date,userId);
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(contexts.count()).isEqualTo(1);
        assertThat(days.count()).isZero();
        assertThat(records.count()).isZero();
    }
    @Test void missingRecordsBecomeAbsentInHistoryAndStatistics() {
        service.configure(eventId,date,Set.of(AttendanceMethod.MANUAL),now.minusSeconds(3600),now.minusSeconds(1));
        when(identity.currentActor()).thenReturn(new Actor(userId,Role.USER));
        assertThat(service.ownHistory(eventId)).singleElement().satisfies(h -> assertThat(h.status()).isEqualTo(AttendanceStatus.ABSENT));
        when(identity.currentActor()).thenReturn(new Actor(organizerId,Role.ADMIN));
        assertThat(queries.statistics(now.minusSeconds(86400),now).eligiblePersonDays()).isEqualTo(1);
        assertThat(queries.statistics(now.minusSeconds(86400),now).attendanceRate()).isZero();
    }
    @Test void selfCancellationPreservesPrivateMetadataAndOnlyChangesOwnRecord() {
        configure();
        service.confirmManual(eventId, date, userId);
        service.note(eventId, date, userId, "Organizer-only note");
        when(identity.currentActor()).thenReturn(new Actor(userId, Role.USER));
        assertThat(service.cancelOwn(eventId, date).status()).isEqualTo(AttendanceStatus.PENDING);
        var saved = store.record(store.day(eventId, date).orElseThrow().id(), userId).orElseThrow();
        assertThat(saved.note()).isEqualTo("Organizer-only note");
        assertThat(saved.cancelledBy()).isEqualTo(userId);
        assertThat(saved.confirmedAt()).isEqualTo(now);
    }
    @Test void concurrentInitializationCreatesOneContextAndDay() throws Exception {
        try (var pool = Executors.newFixedThreadPool(4)) {
            List<Callable<AttendanceDayDto>> calls = java.util.stream.IntStream.range(0,8).mapToObj(i ->
                    (Callable<AttendanceDayDto>) () -> service.configure(eventId,date,Set.of(AttendanceMethod.MANUAL),
                            now.minusSeconds(3600),now.plusSeconds(3600))).toList();
            Set<UUID> ids = new HashSet<>();
            for (Future<AttendanceDayDto> result : pool.invokeAll(calls)) ids.add(result.get().id());
            assertThat(ids).hasSize(1);
        }
        assertThat(contexts.count()).isEqualTo(1);
        assertThat(days.count()).isEqualTo(1);
    }
    @Test void tagRenameAndDeletionUpdateJpaAssociations() {
        configure();
        AttendanceTagDto tag = service.createTag(eventId, "First");
        service.assignTags(eventId, date, userId, List.of(tag.id()));
        service.renameTag(eventId, tag.id(), "Renamed");
        assertThat(store.tags(store.record(store.day(eventId,date).orElseThrow().id(),userId).orElseThrow().id()))
                .containsExactly("Renamed");
        service.deleteTag(eventId, tag.id());
        assertThat(service.tags(eventId)).isEmpty();
        assertThat(store.tags(store.record(store.day(eventId,date).orElseThrow().id(),userId).orElseThrow().id())).isEmpty();
    }
    @Test void confirmationTimeIsStableAcrossTransactionsAtDatabasePrecision() {
        configure();
        when(clock.instant()).thenReturn(now.plusNanos(123456789));
        AttendanceEntryDto first = service.confirmManual(eventId, date, userId);
        AttendanceEntryDto repeated = service.confirmManual(eventId, date, userId);
        assertThat(first.confirmedAt()).isEqualTo(now.plusNanos(123456000));
        assertThat(repeated.confirmedAt()).isEqualTo(first.confirmedAt());
    }
    @Test void fractionalEventTimesDoNotInvalidateFreshConfigurationAfterReload() {
        when(events.get(eventId)).thenReturn(new Event(eventId, organizerId,
                now.minusSeconds(7200).plusNanos(123456789), now.plusSeconds(7200).plusNanos(123456789), false));
        configure();
        assertThat(service.days(eventId)).singleElement().satisfies(d -> assertThat(d.configurationCurrent()).isTrue());
        assertThat(service.confirmManual(eventId, date, userId).status()).isEqualTo(AttendanceStatus.PRESENT);
    }
    @Test void databaseEnforcesUniquePersonPerDay() {
        configure();
        service.confirmManual(eventId,date,userId);
        UUID dayId = store.day(eventId,date).orElseThrow(null).id();
        AttendanceRecordEntity duplicate = new AttendanceRecordEntity();
        duplicate.setDay(days.getReferenceById(dayId));
        duplicate.setUserId(userId);
        assertThatThrownBy(() -> records.saveAndFlush(duplicate))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
}
