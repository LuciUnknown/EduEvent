package pl.io.backend.registration.adapter.external;

import org.springframework.stereotype.Component;
import pl.io.backend.event.domain.enums.EventStatus;
import pl.io.backend.event.integration.provided.EventInfo;
import pl.io.backend.event.integration.provided.EventProvider;
import pl.io.backend.event.service.exception.EventNotFoundException;
import pl.io.backend.registration.exception.EventNotAvailableException;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Component
public class RegistrationEventAdapter implements EventPort {

    private final EventProvider eventProvider;

    public RegistrationEventAdapter(EventProvider eventProvider) {
        this.eventProvider = eventProvider;
    }

    @Override
    public int getParticipantLimit(UUID eventId) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        try {
            EventInfo event = eventProvider.getEvent(eventId);
            if (event == null) {
                throw new EventNotAvailableException(eventId);
            }
            return event.limit();
        } catch (EventNotFoundException ex) {
            throw new EventNotAvailableException(eventId);
        }
    }

    @Override
    public boolean isRegistrationOpen(UUID eventId) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        try {
            EventInfo event = eventProvider.getEvent(eventId);
            return event != null && event.status() == EventStatus.REGISTRATION_OPEN;
        } catch (EventNotFoundException ex) {
            return false;
        }
    }

    @Override
    public Optional<UUID> getEventOwnerId(UUID eventId) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        try {
            EventInfo event = eventProvider.getEvent(eventId);
            if (event == null) {
                throw new EventNotAvailableException(eventId);
            }
            return Optional.ofNullable(event.ownerId());
        } catch (EventNotFoundException ex) {
            throw new EventNotAvailableException(eventId);
        }
    }
}
