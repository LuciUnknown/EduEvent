package pl.io.backend.registration.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import pl.io.backend.registration.adapter.external.UserPort;
import pl.io.backend.registration.exception.RegistrationAccessDeniedException;
import pl.io.backend.registration.exception.RegistrationExceptionHandler;
import pl.io.backend.registration.service.RegistrationManager;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class OrganizerRegistrationControllerTest {

    private MockMvc mockMvc;

    @Mock
    private RegistrationManager registrationManager;

    @Mock
    private UserPort userPort;

    @InjectMocks
    private OrganizerRegistrationController controller;

    private UUID eventId;
    private UUID actorId;
    private UserPort.UserSummary organizerUser;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new RegistrationExceptionHandler())
                .build();
        eventId = UUID.randomUUID();
        actorId = UUID.randomUUID();
        organizerUser = new UserPort.UserSummary(actorId, "org1", "Anna", "Kowalska", "organizer");
    }

    @Test
    void shouldExportParticipantsPdfForAuthenticatedOrganizer() throws Exception {
        byte[] pdfBytes = "%PDF-1.4 sample".getBytes(StandardCharsets.US_ASCII);
        when(userPort.getCurrentUser()).thenReturn(Optional.of(organizerUser));
        when(registrationManager.exportListToPdf(actorId, eventId)).thenReturn(pdfBytes);

        mockMvc.perform(get("/api/events/{eventId}/participants/export/pdf", eventId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"participants-" + eventId + ".pdf\""
                ))
                .andExpect(content().bytes(pdfBytes));

        verify(registrationManager).exportListToPdf(actorId, eventId);
    }

    @Test
    void shouldReturn401WhenExportingPdfWithoutAuthentication() throws Exception {
        when(userPort.getCurrentUser()).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/events/{eventId}/participants/export/pdf", eventId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void shouldReturn403WhenParticipantTriesToExportPdf() throws Exception {
        when(userPort.getCurrentUser()).thenReturn(Optional.of(organizerUser));
        when(registrationManager.exportListToPdf(actorId, eventId))
                .thenThrow(new RegistrationAccessDeniedException("Forbidden"));

        mockMvc.perform(get("/api/events/{eventId}/participants/export/pdf", eventId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void shouldExportParticipantsCsvForAuthenticatedOrganizer() throws Exception {
        byte[] csvBytes = "\uFEFFLp,Lista\r\n".getBytes(StandardCharsets.UTF_8);
        when(userPort.getCurrentUser()).thenReturn(Optional.of(organizerUser));
        when(registrationManager.exportListToCsv(actorId, eventId)).thenReturn(csvBytes);

        mockMvc.perform(get("/api/events/{eventId}/participants/export/csv", eventId))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/csv;charset=UTF-8"))
                .andExpect(header().string(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"participants-" + eventId + ".csv\""
                ))
                .andExpect(content().bytes(csvBytes));

        verify(registrationManager).exportListToCsv(actorId, eventId);
    }

    @Test
    void shouldReturn401WhenExportingCsvWithoutAuthentication() throws Exception {
        when(userPort.getCurrentUser()).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/events/{eventId}/participants/export/csv", eventId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }
}
