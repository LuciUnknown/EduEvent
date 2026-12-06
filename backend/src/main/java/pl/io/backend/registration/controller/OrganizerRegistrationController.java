package pl.io.backend.registration.controller;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.io.backend.registration.adapter.external.UserPort;
import pl.io.backend.registration.dto.EventParticipantsResponse;
import pl.io.backend.registration.dto.SeatsLimitUpdateResponse;
import pl.io.backend.registration.dto.UpdateSeatsLimitRequest;
import pl.io.backend.registration.exception.UnauthenticatedException;
import pl.io.backend.registration.service.RegistrationManager;

import java.util.UUID;

@RestController
@RequestMapping("/api/events/{eventId}")
public class OrganizerRegistrationController {
    private final RegistrationManager registrationManager;
    private final UserPort userPort;

    public OrganizerRegistrationController(RegistrationManager registrationManager, UserPort userPort) {
        this.registrationManager = registrationManager;
        this.userPort = userPort;
    }

    @DeleteMapping("/registrations")
    public ResponseEntity<Void> cancelRegistration(@PathVariable UUID eventId) {
        UUID userId = requireAuthenticatedUserId();
        registrationManager.cancelRegistration(userId, eventId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/participants")
    public ResponseEntity<EventParticipantsResponse> getEventParticipants(@PathVariable UUID eventId) {
        var mainList = registrationManager.getMainList(eventId);
        var waitingList = registrationManager.getWaitingList(eventId);
        return ResponseEntity.ok(new EventParticipantsResponse(eventId, mainList, waitingList));
    }

    @GetMapping(value = "/participants/export/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> exportParticipantsToPdf(@PathVariable UUID eventId) {
        UUID actorId = requireAuthenticatedUserId();
        byte[] pdfBytes = registrationManager.exportListToPdf(actorId, eventId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("participants-" + eventId + ".pdf")
                .build());
        headers.setContentLength(pdfBytes.length);
        return new ResponseEntity<>(pdfBytes, headers, HttpStatus.OK);
    }

    @GetMapping(value = "/participants/export/csv", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<byte[]> exportParticipantsToCsv(@PathVariable UUID eventId) {
        UUID actorId = requireAuthenticatedUserId();
        byte[] csvBytes = registrationManager.exportListToCsv(actorId, eventId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv;charset=UTF-8"));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("participants-" + eventId + ".csv")
                .build());
        headers.setContentLength(csvBytes.length);
        return new ResponseEntity<>(csvBytes, headers, HttpStatus.OK);
    }

    @PutMapping("/seats-limit")
    public ResponseEntity<SeatsLimitUpdateResponse> updateSeatsLimit(
            @PathVariable UUID eventId,
            @RequestBody UpdateSeatsLimitRequest request
    ) {
        UUID actorId = requireAuthenticatedUserId();
        int promotedCount = registrationManager.onParticipantLimitIncreased(actorId, eventId, request.newLimit());
        return ResponseEntity.ok(new SeatsLimitUpdateResponse(eventId, request.newLimit(), promotedCount));
    }

    private UUID requireAuthenticatedUserId() {
        return userPort.getCurrentUser()
                .map(UserPort.UserSummary::id)
                .orElseThrow(() -> new UnauthenticatedException("Authentication required"));
    }
}
