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
import pl.io.backend.registration.exception.RegistrationExceptionHandler;
import pl.io.backend.registration.service.RegistrationManager;

import java.nio.charset.StandardCharsets;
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

    @InjectMocks
    private OrganizerRegistrationController controller;

    private UUID eventId;
    private UUID actorId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new RegistrationExceptionHandler())
                .build();
        eventId = UUID.randomUUID();
        actorId = UUID.randomUUID();
    }

    @Test
    void shouldExportParticipantsPdfWithActorHeader() throws Exception {
        byte[] pdfBytes = "%PDF-1.4 sample".getBytes(StandardCharsets.US_ASCII);
        when(registrationManager.exportListToPdf(actorId, eventId)).thenReturn(pdfBytes);

        mockMvc.perform(get("/api/events/{eventId}/participants/export/pdf", eventId)
                        .header("X-User-Id", actorId.toString()))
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
    void shouldExportParticipantsPdfWithoutActorHeader() throws Exception {
        byte[] pdfBytes = "%PDF-1.4 sample".getBytes(StandardCharsets.US_ASCII);
        when(registrationManager.exportListToPdf(null, eventId)).thenReturn(pdfBytes);

        mockMvc.perform(get("/api/events/{eventId}/participants/export/pdf", eventId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(pdfBytes));

        verify(registrationManager).exportListToPdf(null, eventId);
    }

    @Test
    void shouldExportParticipantsCsvWithActorHeader() throws Exception {
        byte[] csvBytes = "\uFEFFLp,Lista\r\n".getBytes(StandardCharsets.UTF_8);
        when(registrationManager.exportListToCsv(actorId, eventId)).thenReturn(csvBytes);

        mockMvc.perform(get("/api/events/{eventId}/participants/export/csv", eventId)
                        .header("X-User-Id", actorId.toString()))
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
    void shouldExportParticipantsCsvWithoutActorHeader() throws Exception {
        byte[] csvBytes = "\uFEFFLp,Lista\r\n".getBytes(StandardCharsets.UTF_8);
        when(registrationManager.exportListToCsv(null, eventId)).thenReturn(csvBytes);

        mockMvc.perform(get("/api/events/{eventId}/participants/export/csv", eventId))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/csv;charset=UTF-8"))
                .andExpect(content().bytes(csvBytes));

        verify(registrationManager).exportListToCsv(null, eventId);
    }
}
