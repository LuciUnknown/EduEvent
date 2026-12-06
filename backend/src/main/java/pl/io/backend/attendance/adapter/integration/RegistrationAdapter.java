package pl.io.backend.attendance.adapter.integration;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import pl.io.backend.attendance.application.port.EventProviderInt;
import pl.io.backend.attendance.application.port.RegistrationProvider;
import pl.io.backend.attendance.application.port.model.Participant;
import pl.io.backend.attendance.application.AttendanceException;
import pl.io.backend.registration.adapter.internal.RegistrationQueryPort;
import pl.io.backend.users.api.UserProvider;
import pl.io.backend.users.api.UserInfo;

@Component
public class RegistrationAdapter implements RegistrationProvider {
    public static final UUID EVENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000101");
    public static final UUID ORGANIZER_ID = UUID.fromString("00000000-0000-0000-0000-000000000102");
    public static final UUID PARTICIPANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000103");
    private final EventProviderInt events;
    private final RegistrationQueryPort registrations;
    private final UserProvider users;

    public RegistrationAdapter(EventProviderInt events, RegistrationQueryPort registrations, UserProvider users) {
        this.events = events;
        this.registrations = registrations;
        this.users = users;
    }

    @Override public List<Participant> mainList(UUID eventId) {
        events.get(eventId);
        return registrations.getMainListUserIds(eventId).stream()
                .map(this::participant)
                .toList();
    }
    // Temporary history mocked until the next registration integration.
    @Override public List<Participant> historicalMainList(UUID eventId, LocalDate date) {
        return mainList(eventId);
    }
    @Override public List<UUID> historicalEventIds(UUID userId) {
        return PARTICIPANT_ID.equals(userId) ? List.of(EVENT_ID) : List.of();
    }

    private Participant participant(UUID userId) {
        UserInfo user = users.findUser(userId).orElseThrow(() -> new AttendanceException(
                AttendanceException.Kind.DEPENDENCY_UNAVAILABLE, "PARTICIPANT_USER_NOT_FOUND",
                "Registered participant was not found in the users module"));
        String name = Stream.of(user.firstName(), user.lastName())
                .filter(Objects::nonNull).map(String::strip).filter(part -> !part.isEmpty())
                .collect(Collectors.joining(" "));
        return new Participant(userId, name.isEmpty() ? user.username() : name);
    }
}
