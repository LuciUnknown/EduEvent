package pl.io.backend.registration.adapter.external;

import java.util.Optional;
import java.util.UUID;

public interface EventPort {
    int getParticipantLimit(UUID eventId);
    boolean isRegistrationOpen(UUID eventId);
    Optional<UUID> getEventOwnerId(UUID eventId);
}
