package pl.io.backend.registration.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import pl.io.backend.registration.adapter.external.UserPort;
import pl.io.backend.registration.domain.RegistrationStatus;
import pl.io.backend.registration.dto.RegistrationResponse;
import pl.io.backend.registration.exception.AlreadyRegisteredException;
import pl.io.backend.registration.exception.EventNotAvailableException;
import pl.io.backend.registration.exception.RegistrationExceptionHandler;
import pl.io.backend.registration.service.RegistrationManager;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ParticipantRegistrationControllerTest {

    private MockMvc mockMvc;

    @Mock
    private RegistrationManager registrationManager;

    @Mock
    private UserPort userPort;

    @InjectMocks
    private ParticipantRegistrationController controller;

    private UUID userId;
    private UUID eventId;
    private UserPort.UserSummary authenticatedUser;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new RegistrationExceptionHandler())
                .build();
        userId = UUID.randomUUID();
        eventId = UUID.randomUUID();
        authenticatedUser = new UserPort.UserSummary(userId, "jkowalski", "Jan", "Kowalski", "participant");
    }

    @Test
    void shouldReturn201CreatedWhenRegistrationSucceeds() throws Exception {
        RegistrationResponse response = new RegistrationResponse(
                UUID.randomUUID(), userId, eventId, RegistrationStatus.MAIN_LIST, Instant.now(), null
        );
        when(userPort.getCurrentUser()).thenReturn(Optional.of(authenticatedUser));
        when(registrationManager.registerParticipant(userId, eventId)).thenReturn(response);

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("MAIN_LIST"))
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.eventId").value(eventId.toString()));
    }

    @Test
    void shouldReturn409ConflictWhenAlreadyRegistered() throws Exception {
        when(userPort.getCurrentUser()).thenReturn(Optional.of(authenticatedUser));
        when(registrationManager.registerParticipant(userId, eventId))
                .thenThrow(new AlreadyRegisteredException(userId, eventId));

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    void shouldReturn404NotFoundWhenEventIsNotAvailable() throws Exception {
        when(userPort.getCurrentUser()).thenReturn(Optional.of(authenticatedUser));
        when(registrationManager.registerParticipant(userId, eventId))
                .thenThrow(new EventNotAvailableException(eventId));

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void shouldReturn401UnauthorizedWhenGuestAttemptsToRegister() throws Exception {
        when(userPort.getCurrentUser()).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    @Test
    void shouldReturn200OkWithUserRegistrations() throws Exception {
        RegistrationResponse response = new RegistrationResponse(
                UUID.randomUUID(), userId, eventId, RegistrationStatus.WAITING_LIST, Instant.now(), 2
        );
        when(userPort.getCurrentUser()).thenReturn(Optional.of(authenticatedUser));
        when(registrationManager.getParticipantRegistrations(userId)).thenReturn(List.of(response));

        mockMvc.perform(get("/api/users/me/registrations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("WAITING_LIST"))
                .andExpect(jsonPath("$[0].queuePosition").value(2));
    }
}
