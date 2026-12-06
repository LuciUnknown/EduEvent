package pl.io.backend.registration.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.io.backend.registration.adapter.external.UserPort;
import pl.io.backend.registration.dto.RegistrationResponse;
import pl.io.backend.registration.exception.UnauthenticatedException;
import pl.io.backend.registration.service.RegistrationManager;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class ParticipantRegistrationController {
    private final RegistrationManager registrationManager;
    private final UserPort userPort;

    public ParticipantRegistrationController(RegistrationManager registrationManager, UserPort userPort) {
        this.registrationManager = registrationManager;
        this.userPort = userPort;
    }

    @PostMapping("/events/{eventId}/registrations")
    public ResponseEntity<RegistrationResponse> registerParticipant(@PathVariable UUID eventId) {
        UUID userId = requireAuthenticatedUserId();
        RegistrationResponse response = registrationManager.registerParticipant(userId, eventId);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/users/me/registrations")
    public ResponseEntity<List<RegistrationResponse>> getMyRegistrations() {
        UUID userId = requireAuthenticatedUserId();
        List<RegistrationResponse> responses = registrationManager.getParticipantRegistrations(userId);
        return ResponseEntity.ok(responses);
    }

    private UUID requireAuthenticatedUserId() {
        return userPort.getCurrentUser()
                .map(UserPort.UserSummary::id)
                .orElseThrow(() -> new UnauthenticatedException("Authentication required"));
    }
}
