package pl.io.backend.attendance.application.port;

import java.util.UUID;
import pl.io.backend.attendance.application.port.model.Event;

public interface EventProviderInt {
    Event get(UUID eventId);
}
