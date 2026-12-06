package pl.io.backend.attendance.application.port;

import java.util.UUID;
import org.springframework.stereotype.Component;
import pl.io.backend.attendance.application.AttendanceException;
import pl.io.backend.attendance.application.port.model.Event;
import pl.io.backend.event.domain.enums.EventStatus;
import pl.io.backend.event.integration.provided.EventInfo;
import pl.io.backend.event.integration.provided.EventProvider;
import pl.io.backend.event.service.exception.EventNotFoundException;

@Component
public class EventsProvider implements EventProviderInt {
    private final pl.io.backend.event.integration.provided.EventProvider events;

    public EventsProvider(EventProvider events) {
        this.events = events;
    }

    @Override
    public Event get(UUID eventId) {
        try {
            EventInfo info = events.getEvent(eventId);
            return new Event(
                    info.id(),
                    info.ownerId(),
                    info.startDate(),
                    info.endDate(),
                    info.status() == EventStatus.CANCELLED
            );
        } catch (EventNotFoundException ex) {
            throw new AttendanceException(
                    AttendanceException.Kind.NOT_FOUND, "EVENT_NOT_FOUND", ex.getMessage()
            );
        }
    }
}
