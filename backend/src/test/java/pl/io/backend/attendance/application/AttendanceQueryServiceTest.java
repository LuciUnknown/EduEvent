package pl.io.backend.attendance.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pl.io.backend.attendance.application.port.AttendancePersistence;
import pl.io.backend.attendance.application.port.EventProviderInt;
import pl.io.backend.attendance.application.port.IdentityProvider;
import pl.io.backend.attendance.application.port.RegistrationProvider;
import pl.io.backend.attendance.application.port.model.Actor;
import pl.io.backend.attendance.application.port.model.Event;
import pl.io.backend.attendance.application.port.model.Participant;
import pl.io.backend.attendance.application.port.model.Role;
import pl.io.backend.attendance.domain.AttendanceDay;
import pl.io.backend.attendance.domain.AttendanceMethod;
import pl.io.backend.attendance.domain.AttendanceRecord;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AttendanceQueryServiceTest {
    private final Instant now = Instant.parse("2026-12-03T11:00:00Z");
    private final UUID eventId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final AttendancePersistence store = mock(AttendancePersistence.class);
    private final RegistrationProvider registrations = mock(RegistrationProvider.class);
    private final EventProviderInt events = mock(EventProviderInt.class);
    private final IdentityProvider identity = mock(IdentityProvider.class);
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    private final AttendancePolicy policy = new AttendancePolicy(identity, clock);
    private final AttendanceQueryService service = new AttendanceQueryService(store, registrations, events, policy,
            mock(AttendanceService.class), clock);
    private AttendanceDay day;
    @BeforeEach void setUp() {
        when(identity.currentActor()).thenReturn(new Actor(UUID.randomUUID(), Role.ADMIN));
        Event event = new Event(eventId, UUID.randomUUID(), now.minusSeconds(7200), now.plusSeconds(7200), false);
        day = new AttendanceDay(UUID.randomUUID(), eventId, LocalDate.of(2026,12,3), Set.of(AttendanceMethod.MANUAL),
                now.minusSeconds(3600), now.minusSeconds(1), event.startsAt(), event.endsAt());
        when(events.get(eventId)).thenReturn(event);
        when(store.closedDays(now.minusSeconds(86400), now, now)).thenReturn(List.of(day));
        when(registrations.historicalMainList(eventId, day.date())).thenReturn(List.of(
                new Participant(userId,"Anna"), new Participant(UUID.randomUUID(),"Jan")));
    }
    @Test void denominatorIncludesEligibleMembersWithoutRecords() {
        when(store.records(day.id())).thenReturn(List.of(new AttendanceRecord(UUID.randomUUID(),day.id(),userId,
                now.minusSeconds(100),AttendanceMethod.MANUAL,userId,null,null,null)));
        var stats = service.statistics(now.minusSeconds(86400), now);
        assertThat(stats.eligiblePersonDays()).isEqualTo(2);
        assertThat(stats.presentPersonDays()).isEqualTo(1);
        assertThat(stats.attendanceRate()).isEqualTo(0.5);
        assertThat(stats.confirmedByEvent()).containsEntry(eventId,1L);
    }
    @Test void cancelledConfirmationDoesNotCount() {
        when(store.records(day.id())).thenReturn(List.of(new AttendanceRecord(UUID.randomUUID(),day.id(),userId,
                now.minusSeconds(100),AttendanceMethod.QR,userId,null,now,userId)));
        assertThat(service.statistics(now.minusSeconds(86400), now).presentPersonDays()).isZero();
    }
    @Test void legacyDayWithoutSnapshotRemainsInStatistics() {
        AttendanceDay legacy = new AttendanceDay(day.id(), eventId, day.date(), day.methods(), day.opensAt(), day.closesAt(), null, null);
        when(store.closedDays(now.minusSeconds(86400), now, now)).thenReturn(List.of(legacy));
        assertThat(service.statistics(now.minusSeconds(86400), now).eligiblePersonDays()).isEqualTo(2);
    }
    @Test void emptyPeriodHasNoRate() {
        assertThat(service.statistics(now, now.plusSeconds(1)).attendanceRate()).isNull();
    }
    @Test void ordinaryUserCannotReadAdministrativeData() {
        when(identity.currentActor()).thenReturn(new Actor(userId, Role.USER));
        assertThatThrownBy(() -> service.findByUserId(UUID.randomUUID())).isInstanceOf(AttendanceException.class);
        assertThatThrownBy(() -> service.statistics(now.minusSeconds(1), now)).isInstanceOf(AttendanceException.class);
        verifyNoInteractions(store);
    }
}
