package pl.io.backend.attendance.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import pl.io.backend.attendance.api.dto.AttendanceEntryDto;
import pl.io.backend.attendance.api.dto.AttendanceQuery;
import pl.io.backend.attendance.api.dto.AttendanceSort;
import pl.io.backend.attendance.api.dto.IssuedConfirmationAccessDto;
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
import pl.io.backend.attendance.domain.AttendanceStatus;
import pl.io.backend.attendance.domain.ConfirmationAccess;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AttendanceServiceTest {
    private final UUID eventId = UUID.randomUUID();
    private final UUID organizerId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-12-03T11:00:00Z");
    private final LocalDate date = LocalDate.of(2026, 12, 3);
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    private final AttendancePersistence store = mock(AttendancePersistence.class);
    private final IdentityProvider identity = mock(IdentityProvider.class);
    private final EventProviderInt events = mock(EventProviderInt.class);
    private final RegistrationProvider registrations = mock(RegistrationProvider.class);
    private final AttendancePolicy policy = new AttendancePolicy(identity, clock);
    private final AttendanceService service = new AttendanceService(store, events, registrations, policy, clock);
    private Event event;
    private AttendanceDay day;
    private final String token = "a".repeat(43);

    @BeforeEach void setUp() {
        event = new Event(eventId, organizerId, now.minusSeconds(7200), now.plusSeconds(7200), false);
        day = new AttendanceDay(UUID.randomUUID(), eventId, date, Set.of(AttendanceMethod.MANUAL, AttendanceMethod.QR, AttendanceMethod.FORM),
                now.minusSeconds(3600), now.plusSeconds(3600), event.startsAt(), event.endsAt());
        when(identity.currentActor()).thenReturn(new Actor(userId, Role.USER));
        when(events.get(eventId)).thenReturn(event);
        when(store.day(eventId, date)).thenReturn(Optional.of(day));
        when(store.day(day.id())).thenReturn(Optional.of(day));
        when(registrations.mainList(eventId)).thenReturn(List.of(new Participant(userId, "Anna")));
        when(store.saveRecord(any())).thenAnswer(i -> i.getArgument(0));
        when(store.eventIdForAccess(AttendanceService.hash(token))).thenReturn(Optional.of(eventId));
        access(AttendanceMethod.QR, false, now.plusSeconds(100));
    }
    private void access(AttendanceMethod method, boolean revoked, Instant expires) {
        when(store.access(AttendanceService.hash(token))).thenReturn(Optional.of(
                new ConfirmationAccess(UUID.randomUUID(), day.id(), method, AttendanceService.hash(token), expires, revoked)));
    }
    private void organizer() { when(identity.currentActor()).thenReturn(new Actor(organizerId, Role.ORGANIZER)); }
    private void fails(String code, org.assertj.core.api.ThrowableAssert.ThrowingCallable operation) {
        assertThatThrownBy(operation).isInstanceOfSatisfying(AttendanceException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }
    @ParameterizedTest @EnumSource(value = AttendanceMethod.class, names = {"QR", "FORM"})
    void confirmsSelfWithServerIdentityAndTime(AttendanceMethod method) {
        access(method, false, now.plusSeconds(100));
        var entry = service.confirm(token);
        assertThat(entry.eventId()).isEqualTo(eventId);
        verify(store).saveRecord(argThat(r -> r.userId().equals(userId) && r.confirmedBy().equals(userId)));
        assertThat(entry.confirmedAt()).isEqualTo(now);
        assertThat(entry.method()).isEqualTo(method);
        assertThat(entry.status()).isEqualTo(AttendanceStatus.PRESENT);
        verify(store).lock(eventId);
    }
    @Test void duplicatePreservesOriginalConfirmation() {
        AttendanceRecord original = new AttendanceRecord(UUID.randomUUID(), day.id(), userId, now.minusSeconds(30), AttendanceMethod.MANUAL,
                organizerId, "note", null, null);
        when(store.record(day.id(), userId)).thenReturn(Optional.of(original));
        var result = service.confirm(token);
        assertThat(result.confirmedAt()).isEqualTo(original.confirmedAt());
        assertThat(result.method()).isEqualTo(AttendanceMethod.MANUAL);
        verify(store, never()).saveRecord(any());
    }
    @Test void reserveListCannotConfirm() {
        when(registrations.mainList(eventId)).thenReturn(List.of());
        fails("MAIN_LIST_REQUIRED", () -> service.confirm(token));
        verify(store, never()).saveRecord(any());
    }
    @Test void revokedAccessCannotConfirm() {
        access(AttendanceMethod.QR, true, now.plusSeconds(100));
        fails("ACCESS_UNAVAILABLE", () -> service.confirm(token));
    }
    @Test void expiredAccessCannotConfirmAtBoundary() {
        access(AttendanceMethod.QR, false, now);
        fails("ACCESS_UNAVAILABLE", () -> service.confirm(token));
    }
    @Test void previewNeverWritesAttendance() {
        assertThat(service.preview(token).eventId()).isEqualTo(eventId);
        verify(store, never()).saveRecord(any());
        verify(store, never()).lock(any());
    }
    @Test void cancelledEventRejectsConfirmation() {
        when(events.get(eventId)).thenReturn(new Event(eventId, organizerId, event.startsAt(), event.endsAt(), true));
        fails("EVENT_CANCELLED", () -> service.confirm(token));
    }
    @Test void shiftedEventRequiresReconfiguration() {
        when(events.get(eventId)).thenReturn(new Event(eventId, organizerId, event.startsAt(), event.endsAt().plusSeconds(1), false));
        fails("RECONFIGURATION_REQUIRED", () -> service.confirm(token));
    }
    @Test void eventEndBlocksAllMutations() {
        organizer();
        when(events.get(eventId)).thenReturn(new Event(eventId, organizerId, event.startsAt(), now, false));
        fails("EVENT_ENDED", () -> service.note(eventId, date, userId, "note"));
        fails("EVENT_ENDED", () -> service.cancel(eventId, date, userId));
        fails("EVENT_ENDED", () -> service.createTag(eventId, "tag"));
        fails("EVENT_ENDED", () -> service.configure(eventId, date, Set.of(AttendanceMethod.MANUAL), day.opensAt(), day.closesAt()));
    }
    @Test void foreignOrganizerCannotManage() {
        when(identity.currentActor()).thenReturn(new Actor(UUID.randomUUID(), Role.ORGANIZER));
        fails("EVENT_ACCESS_DENIED", () -> service.confirmManual(eventId, date, userId));
    }
    @Test void manualConfirmationUsesOrganizerAsAuthor() {
        organizer();
        assertThat(service.confirmManual(eventId, date, userId).confirmedBy()).isEqualTo(organizerId);
    }
    @Test void disabledManualMethodRejectsConfirmation() {
        organizer();
        AttendanceDay qrOnly = new AttendanceDay(day.id(), eventId, date, Set.of(AttendanceMethod.QR), day.opensAt(), day.closesAt(), event.startsAt(), event.endsAt());
        when(store.day(eventId, date)).thenReturn(Optional.of(qrOnly));
        fails("MANUAL_UNAVAILABLE", () -> service.confirmManual(eventId, date, userId));
    }
    @Test void noteDoesNotChangeConfirmationMetadata() {
        organizer();
        AttendanceRecord original = new AttendanceRecord(UUID.randomUUID(), day.id(), userId, now.minusSeconds(30), AttendanceMethod.QR, userId, null, null, null);
        when(store.record(day.id(), userId)).thenReturn(Optional.of(original));
        AttendanceEntryDto result = service.note(eventId, date, userId, "updated");
        assertThat(result.confirmedAt()).isEqualTo(original.confirmedAt());
        assertThat(result.method()).isEqualTo(AttendanceMethod.QR);
        assertThat(result.note()).isEqualTo("updated");
    }
    @Test void cancelPreservesOriginalConfirmationAndTracksActor() {
        organizer();
        AttendanceRecord original = new AttendanceRecord(UUID.randomUUID(), day.id(), userId, now.minusSeconds(30), AttendanceMethod.QR, userId, "note", null, null);
        when(store.record(day.id(), userId)).thenReturn(Optional.of(original));
        AttendanceEntryDto result = service.cancel(eventId, date, userId);
        assertThat(result.confirmedAt()).isEqualTo(original.confirmedAt());
        assertThat(result.cancelledAt()).isEqualTo(now);
        assertThat(result.cancelledBy()).isEqualTo(organizerId);
        assertThat(result.status()).isEqualTo(AttendanceStatus.PENDING);
    }
    @Test void statusChangesExactlyAtWindowEndWithoutWrite() {
        assertThat(AttendanceService.status(null, day, day.closesAt().minusNanos(1))).isEqualTo(AttendanceStatus.PENDING);
        assertThat(AttendanceService.status(null, day, day.closesAt())).isEqualTo(AttendanceStatus.ABSENT);
        verify(store, never()).saveRecord(any());
    }
    @Test void accessStoresOnlyHash() {
        organizer();
        IssuedConfirmationAccessDto issued = service.issueAccess(eventId, date, AttendanceMethod.QR, now.plusSeconds(120));
        assertThat(issued.token()).hasSize(43);
        verify(store).createAccess(argThat(a -> !a.tokenHash().equals(issued.token())
                && a.tokenHash().equals(AttendanceService.hash(issued.token()))));
        verify(store).revokeAccess(day.id(), AttendanceMethod.QR);
    }
    @Test void historyIncludesUnconfirmedHistoricalMember() {
        when(registrations.historicalEventIds(userId)).thenReturn(List.of(eventId));
        when(store.days(eventId)).thenReturn(List.of(day));
        when(registrations.historicalMainList(eventId, date)).thenReturn(List.of(new Participant(userId, "Anna")));
        assertThat(service.ownHistory(null)).singleElement().satisfies(h -> {
            assertThat(h.status()).isEqualTo(AttendanceStatus.PENDING);
            assertThat(h.eventId()).isEqualTo(eventId);
        });
    }
    @Test void paginationFiltersWithoutDroppingUnconfirmedMembers() {
        organizer();
        AttendanceQuery query = new AttendanceQuery("ann", null, AttendanceStatus.PENDING, null, AttendanceSort.NAME, false, 0, 10);
        assertThat(service.list(eventId, date, query).content()).singleElement().satisfies(e ->
                assertThat(e.userId()).isEqualTo(userId));
    }
    @Test void accessExpiringWhileRosterLoadsCannotBeConfirmed() {
        Clock changingClock = mock(Clock.class);
        when(changingClock.instant()).thenAnswer(i -> clock.instant());
        AttendancePolicy changingPolicy = new AttendancePolicy(identity, changingClock);
        AttendanceService changingService = new AttendanceService(store, events, registrations, changingPolicy, changingClock);
        when(registrations.mainList(eventId)).thenAnswer(i -> {
            when(changingClock.instant()).thenReturn(now.plusSeconds(101));
            return List.of(new Participant(userId, "Anna"));
        });
        fails("ACCESS_UNAVAILABLE", () -> changingService.confirm(token));
        verify(store, never()).saveRecord(any());
    }
    @Test void eventEndingWhileRosterLoadsBlocksManualConfirmation() {
        organizer();
        when(registrations.mainList(eventId)).thenAnswer(i -> {
            when(events.get(eventId)).thenReturn(new Event(eventId, organizerId, event.startsAt(), now, false));
            return List.of(new Participant(userId, "Anna"));
        });
        fails("EVENT_ENDED", () -> service.confirmManual(eventId, date, userId));
        verify(store, never()).saveRecord(any());
    }
    @Test void participantCanCancelOnlyOwnConfirmationWithoutChangingRegistration() {
        AttendanceRecord original = new AttendanceRecord(UUID.randomUUID(), day.id(), userId, now.minusSeconds(30), AttendanceMethod.QR,
                userId, "private note", null, null);
        when(store.record(day.id(), userId)).thenReturn(Optional.of(original));
        assertThat(service.cancelOwn(eventId, date).status()).isEqualTo(AttendanceStatus.PENDING);
        verify(store).saveRecord(argThat(r -> r.userId().equals(userId) && r.cancelledBy().equals(userId)
                && r.confirmedAt().equals(original.confirmedAt())));
        verifyNoInteractions(registrations);
    }
    @Test void participantCannotCancelSomeoneElsesRecord() {
        fails("RECORD_NOT_FOUND", () -> service.cancelOwn(eventId, date));
        verify(store).record(day.id(), userId);
        verify(store, never()).saveRecord(any());
    }
    @Test void participantCannotCancelAfterEventEnd() {
        when(events.get(eventId)).thenReturn(new Event(eventId, organizerId, event.startsAt(), now, false));
        fails("EVENT_ENDED", () -> service.cancelOwn(eventId, date));
        verify(store, never()).saveRecord(any());
    }
    @ParameterizedTest @ValueSource(strings = {"NOTE", "TAGS", "CANCEL"})
    void eventEndingDuringRosterReadBlocksMetadataChanges(String operation) {
        organizer();
        when(registrations.mainList(eventId)).thenAnswer(i -> {
            when(events.get(eventId)).thenReturn(new Event(eventId, organizerId, event.startsAt(), now, false));
            return List.of(new Participant(userId, "Anna"));
        });
        fails("EVENT_ENDED", () -> {
            switch (operation) {
                case "NOTE" -> service.note(eventId, date, userId, "note");
                case "TAGS" -> service.assignTags(eventId, date, userId, List.of());
                case "CANCEL" -> service.cancel(eventId, date, userId);
                default -> throw new AssertionError(operation);
            }
        });
        verify(store, never()).saveRecord(any());
        verify(store, never()).setTags(any(), any());
    }
    @ParameterizedTest @CsvSource({"2026-03-29,23", "2026-10-25,25"})
    void wholeLocalDayConfigurationHandlesDaylightSaving(LocalDate localDate, long expectedHours) {
        organizer();
        Instant open = localDate.atStartOfDay(AttendancePolicy.ZONE).toInstant();
        Instant close = localDate.plusDays(1).atStartOfDay(AttendancePolicy.ZONE).toInstant();
        Clock localClock = Clock.fixed(open.plusSeconds(3600), ZoneOffset.UTC);
        when(events.get(eventId)).thenReturn(new Event(eventId, organizerId, open.minusSeconds(86400), close.plusSeconds(86400), false));
        when(store.saveDay(any())).thenAnswer(i -> i.getArgument(0));
        var localService = new AttendanceService(store, events, registrations, new AttendancePolicy(identity, localClock), localClock);
        var configured = localService.configure(eventId, localDate, Set.of(AttendanceMethod.MANUAL), open, close);
        assertThat(Duration.between(configured.opensAt(), configured.closesAt()).toHours()).isEqualTo(expectedHours);
    }
    @Test void emptyMethodsRejected() {
        organizer();
        fails("INVALID_WINDOW", () -> service.configure(eventId, date, Set.of(), day.opensAt(), day.closesAt()));
    }
}
