package pl.io.backend.registration.service;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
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
import pl.io.backend.registration.exception.RegistrationAccessDeniedException;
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
class RegistrationPdfExporterTest {

    private final RegistrationPdfExporter exporter = new RegistrationPdfExporter();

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
    void shouldGenerateValidPdfWithMainAndWaitingListsInWarsawTimezone() throws Exception {
        UUID eventId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID mainUser1 = UUID.fromString("22222222-2222-2222-2222-222222222221");
        UUID mainUser2 = UUID.fromString("22222222-2222-2222-2222-222222222222");
        UUID waitingUser1 = UUID.fromString("33333333-3333-3333-3333-333333333331");

        List<RegistrationResponse> mainList = List.of(
                new RegistrationResponse(UUID.randomUUID(), mainUser1, eventId, RegistrationStatus.MAIN_LIST, Instant.parse("2026-07-01T10:00:00Z"), null),
                new RegistrationResponse(UUID.randomUUID(), mainUser2, eventId, RegistrationStatus.MAIN_LIST, Instant.parse("2026-07-01T10:15:30Z"), null)
        );
        List<RegistrationResponse> waitingList = List.of(
                new RegistrationResponse(UUID.randomUUID(), waitingUser1, eventId, RegistrationStatus.WAITING_LIST, Instant.parse("2026-07-01T11:00:00Z"), 1)
        );

        byte[] pdfBytes = exporter.export(eventId, 2, mainList, waitingList);

        assertThat(pdfBytes).isNotEmpty();
        assertThat(new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        try (PdfReader reader = new PdfReader(pdfBytes)) {
            assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            String text = new PdfTextExtractor(reader).getTextFromPage(1);

            assertThat(text).contains("EduEvent");
            assertThat(text).contains(eventId.toString());
            assertThat(text).contains("Lista główna (2)");
            assertThat(text).contains("Lista rezerwowa (1)");
            assertThat(text).contains(mainUser1.toString());
            assertThat(text).contains(mainUser2.toString());
            assertThat(text).contains(waitingUser1.toString());
            assertThat(text).contains("#1");
            assertThat(text).contains("2026-07-01 12:00:00");
        }
    }

    @Test
    void shouldGenerateValidPdfWhenBothListsAreEmpty() throws Exception {
        UUID eventId = UUID.randomUUID();

        byte[] pdfBytes = exporter.export(eventId, 50, List.of(), List.of());

        assertThat(pdfBytes).isNotEmpty();
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(text).contains("Brak uczestników na liście głównej.");
            assertThat(text).contains("Lista rezerwowa jest pusta.");
        }
    }

    @Test
    void shouldRejectNullEventId() {
        assertThatThrownBy(() -> exporter.export(null, 50, List.of(), List.of()))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldExportEventParticipantsViaRegistrationManager() throws Exception {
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
                .thenReturn(Optional.of(new UserPort.UserSummary(actorId, "admin", "Admin", "User", "admin")));
        when(userPort.findUser(mainUser))
                .thenReturn(Optional.of(new UserPort.UserSummary(mainUser, "jkowalski", "Jan", "Kowalski", "participant")));
        when(userPort.findUser(waitingUser)).thenReturn(Optional.empty());
        when(eventPort.getParticipantLimit(eventId)).thenReturn(1);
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
                exporter,
                new RegistrationCsvExporter()
        );

        byte[] pdfBytes = manager.exportListToPdf(actorId, eventId);

        assertThat(pdfBytes).isNotEmpty();
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(text).contains("Jan Kowalski");
            assertThat(text).contains(mainUser.toString());
            assertThat(text).contains(waitingUser.toString());
            assertThat(text).contains("2026-12-06 10:00:00");
        }
    }

    @Test
    void shouldDenyPdfExportForParticipantRole() {
        UUID participantId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        when(userPort.findUser(participantId))
                .thenReturn(Optional.of(new UserPort.UserSummary(participantId, "student", "Anna", "Nowak", "participant")));

        RegistrationManager manager = new RegistrationManager(
                registrationRepository,
                waitingListManager,
                eventPort,
                calendarPort,
                notificationPort,
                userPort,
                exporter,
                new RegistrationCsvExporter()
        );

        assertThatThrownBy(() -> manager.exportListToPdf(participantId, eventId))
                .isInstanceOf(RegistrationAccessDeniedException.class);
    }
}
