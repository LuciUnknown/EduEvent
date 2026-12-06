package pl.io.backend.registration.domain;

import jakarta.persistence.*;
import pl.io.backend.registration.exception.InvalidRegistrationStatusException;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(
        name = "registrations",
        indexes = {
                @Index(name = "idx_registrations_queue", columnList = "event_id, status, created_at")
        }
)
public class Registration {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private RegistrationStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Registration() {

    }

    public Registration(UUID userID, UUID eventID, RegistrationStatus status) {
        this.userId = Objects.requireNonNull(userID, "userID must not be null");
        this.eventId = Objects.requireNonNull(eventID, "eventID must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.createdAt = Instant.now();
    }

    public void promoteToMainList() {
        if (this.status != RegistrationStatus.WAITING_LIST) {
            throw new InvalidRegistrationStatusException(
                    "Cannot promote registration #%s from status %s to MAIN_LIST".formatted(this.id, this.status)
            );
        }
        this.status = RegistrationStatus.MAIN_LIST;
    }

    public void cancel() {
        if (this.status == RegistrationStatus.CANCELLED) {
            throw new InvalidRegistrationStatusException(
                    "Registration #%s is already cancelled".formatted(this.id)
            );
        }
        this.status = RegistrationStatus.CANCELLED;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getEventId() {
        return eventId;
    }

    public RegistrationStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
