package pl.io.backend.registration.adapter.external;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.io.backend.event.domain.enums.EventStatus;
import pl.io.backend.event.integration.provided.EventInfo;
import pl.io.backend.event.integration.provided.EventProvider;
import pl.io.backend.event.service.exception.EventNotFoundException;
import pl.io.backend.registration.exception.EventNotAvailableException;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegistrationEventAdapterTest {

    @Mock
    private EventProvider eventProvider;

    @InjectMocks
    private RegistrationEventAdapter adapter;

    private EventInfo sampleEvent(UUID eventId, int limit, EventStatus status) {
        return new EventInfo(
                eventId,
                "Workshop",
                "Description",
                "Agenda",
                limit,
                Instant.parse("2026-12-10T10:00:00Z"),
                Instant.parse("2026-12-10T12:00:00Z"),
                UUID.randomUUID(),
                status,
                null,
                null,
                null,
                Set.of(),
                List.of(),
                List.of()
        );
    }

    @Test
    void shouldReturnParticipantLimitFromEventProvider() {
        UUID eventId = UUID.randomUUID();
        when(eventProvider.getEvent(eventId)).thenReturn(sampleEvent(eventId, 30, EventStatus.REGISTRATION_OPEN));

        int limit = adapter.getParticipantLimit(eventId);

        assertThat(limit).isEqualTo(30);
    }

    @Test
    void shouldThrowEventNotAvailableWhenEventDoesNotExistOnLimitCheck() {
        UUID eventId = UUID.randomUUID();
        when(eventProvider.getEvent(eventId)).thenThrow(new EventNotFoundException("Not found"));

        assertThatThrownBy(() -> adapter.getParticipantLimit(eventId))
                .isInstanceOf(EventNotAvailableException.class);
    }

    @Test
    void shouldReturnTrueWhenEventStatusIsRegistrationOpen() {
        UUID eventId = UUID.randomUUID();
        when(eventProvider.getEvent(eventId)).thenReturn(sampleEvent(eventId, 20, EventStatus.REGISTRATION_OPEN));

        assertThat(adapter.isRegistrationOpen(eventId)).isTrue();
    }

    @Test
    void shouldReturnFalseWhenEventStatusIsNotRegistrationOpen() {
        UUID eventId = UUID.randomUUID();
        for (EventStatus status : List.of(
                EventStatus.DRAFT,
                EventStatus.PUBLISHED,
                EventStatus.REGISTRATION_CLOSED,
                EventStatus.IN_PROGRESS,
                EventStatus.ENDED,
                EventStatus.CANCELLED,
                EventStatus.ARCHIVED
        )) {
            when(eventProvider.getEvent(eventId)).thenReturn(sampleEvent(eventId, 20, status));
            assertThat(adapter.isRegistrationOpen(eventId)).isFalse();
        }
    }

    @Test
    void shouldReturnFalseWhenEventDoesNotExistOnRegistrationOpenCheck() {
        UUID eventId = UUID.randomUUID();
        when(eventProvider.getEvent(eventId)).thenThrow(new EventNotFoundException("Not found"));

        assertThat(adapter.isRegistrationOpen(eventId)).isFalse();
    }

    @Test
    void shouldReturnEventOwnerIdFromEventProvider() {
        UUID eventId = UUID.randomUUID();
        EventInfo event = sampleEvent(eventId, 20, EventStatus.REGISTRATION_OPEN);
        when(eventProvider.getEvent(eventId)).thenReturn(event);

        assertThat(adapter.getEventOwnerId(eventId)).contains(event.ownerId());
    }

    @Test
    void shouldThrowEventNotAvailableWhenEventDoesNotExistOnOwnerCheck() {
        UUID eventId = UUID.randomUUID();
        when(eventProvider.getEvent(eventId)).thenThrow(new EventNotFoundException("Not found"));

        assertThatThrownBy(() -> adapter.getEventOwnerId(eventId))
                .isInstanceOf(EventNotAvailableException.class);
    }

    @Test
    void shouldRejectNullEventId() {
        assertThatThrownBy(() -> adapter.getParticipantLimit(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.isRegistrationOpen(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.getEventOwnerId(null)).isInstanceOf(NullPointerException.class);
    }
}
