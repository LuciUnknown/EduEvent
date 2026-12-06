package pl.io.backend.registration.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import pl.io.backend.registration.adapter.external.CalendarPort;
import pl.io.backend.registration.adapter.external.EventPort;
import pl.io.backend.registration.adapter.external.NotificationPort;
import pl.io.backend.registration.adapter.external.UserPort;
import pl.io.backend.registration.domain.Registration;
import pl.io.backend.registration.domain.RegistrationStatus;
import pl.io.backend.registration.dto.RegistrationResponse;
import pl.io.backend.registration.repository.RegistrationRepository;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegistrationCsvExporterTest {

    private final RegistrationCsvExporter exporter = new RegistrationCsvExporter();

    @Mock
    private RegistrationRepository registrationRepository;

    @Mock
    private WaitingListManager waitingListManager;

    @Mock
    private EventPort eventPort;

    @Mock
    private CalendarPort calendarPort;

    @Mock
    private NotificationPort notificationPort;

    @Mock
    private UserPort userPort;

    @Test
    void shouldGenerateUtf8BomCsvWithMainAndWaitingListsInWarsawTimezone() {
        UUID eventId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID mainUser = UUID.fromString("22222222-2222-2222-2222-222222222221");
        UUID waitingUser = UUID.fromString("33333333-3333-3333-3333-333333333331");

        List<RegistrationResponse> mainList = List.of(
                new RegistrationResponse(UUID.randomUUID(), mainUser, eventId, RegistrationStatus.MAIN_LIST, Instant.parse("2026-07-01T10:00:00Z"), null)
        );
        List<RegistrationResponse> waitingList = List.of(
                new RegistrationResponse(UUID.randomUUID(), waitingUser, eventId, RegistrationStatus.WAITING_LIST, Instant.parse("2026-07-01T11:30:15Z"), 1)
        );

        byte[] csvBytes = exporter.export(eventId, mainList, waitingList);
        String csv = new String(csvBytes, StandardCharsets.UTF_8);

        assertThat(csv).startsWith("\uFEFFLp,Lista,Pozycja w kolejce,Uczestnik,ID uczestnika,ID wydarzenia,Status,Data zapisu (Europe/Warsaw)\r\n");
        String[] lines = csv.substring(1).split("\r\n");
        assertThat(lines).hasSize(3);
        assertThat(lines[1]).isEqualTo(
                "1,Lista główna,," + mainUser + "," + mainUser + "," + eventId + ",MAIN_LIST,2026-07-01 12:00:00"
        );
        assertThat(lines[2]).isEqualTo(
                "2,Lista rezerwowa,1," + waitingUser + "," + waitingUser + "," + eventId + ",WAITING_LIST,2026-07-01 13:30:15"
        );
    }

    @Test
    void shouldGenerateHeaderOnlyWhenBothListsAreEmpty() {
        UUID eventId = UUID.randomUUID();

        byte[] csvBytes = exporter.export(eventId, List.of(), List.of());
        String csv = new String(csvBytes, StandardCharsets.UTF_8);

        assertThat(csv).isEqualTo(
                "\uFEFFLp,Lista,Pozycja w kolejce,Uczestnik,ID uczestnika,ID wydarzenia,Status,Data zapisu (Europe/Warsaw)\r\n"
        );
    }

    @Test
    void shouldRejectNullEventId() {
        assertThatThrownBy(() -> exporter.export(null, List.of(), List.of()))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldExportEventParticipantsCsvViaRegistrationManager() {
        UUID actorId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID mainUser = UUID.randomUUID();
        UUID waitingUser = UUID.randomUUID();

        Registration mainReg = new Registration(mainUser, eventId, RegistrationStatus.MAIN_LIST);
        ReflectionTestUtils.setField(mainReg, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(mainReg, "createdAt", Instant.parse("2026-12-06T09:00:00Z"));

        Registration waitingReg = new Registration(waitingUser, eventId, RegistrationStatus.WAITING_LIST);
        ReflectionTestUtils.setField(waitingReg, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(waitingReg, "createdAt", Instant.parse("2026-12-06T09:05:00Z"));

        when(userPort.findUser(actorId))
                .thenReturn(Optional.of(new UserPort.UserSummary(actorId, "org", "Jan", "Organizator", "organizer")));
        when(eventPort.getEventOwnerId(eventId)).thenReturn(Optional.of(actorId));
        when(userPort.findUser(mainUser))
                .thenReturn(Optional.of(new UserPort.UserSummary(mainUser, "akowalska", "Anna", "Kowalska", "participant")));
        when(userPort.findUser(waitingUser)).thenReturn(Optional.empty());
        when(registrationRepository.findByEventIdAndStatusOrderByCreatedAtAscIdAsc(eventId, RegistrationStatus.MAIN_LIST))
                .thenReturn(List.of(mainReg));
        when(registrationRepository.findWaitingByEventOrderByCreatedAtAsc(eventId))
                .thenReturn(List.of(waitingReg));
        when(waitingListManager.getQueuePosition(waitingReg)).thenReturn(1);

        RegistrationManager manager = new RegistrationManager(
                registrationRepository,
                waitingListManager,
                eventPort,
                calendarPort,
                notificationPort,
                userPort,
                new RegistrationPdfExporter(),
                exporter
        );

        byte[] csvBytes = manager.exportListToCsv(actorId, eventId);
        String csv = new String(csvBytes, StandardCharsets.UTF_8);

        assertThat(csv).contains("Anna Kowalska");
        assertThat(csv).contains(mainUser.toString());
        assertThat(csv).contains(waitingUser.toString());
        assertThat(csv).contains("2026-12-06 10:00:00");
        assertThat(csv).contains("2026-12-06 10:05:00");
    }
}
