package pl.io.backend.attendance.adapter.integration;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pl.io.backend.attendance.application.AttendanceException;
import pl.io.backend.attendance.application.port.EventProviderInt;
import pl.io.backend.attendance.application.port.model.Participant;
import pl.io.backend.registration.adapter.internal.RegistrationQueryPort;
import pl.io.backend.users.api.UserInfo;
import pl.io.backend.users.api.UserProvider;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RegistrationAdapterTest {
    private final EventProviderInt events = mock(EventProviderInt.class);
    private final RegistrationQueryPort registrations = mock(RegistrationQueryPort.class);
    private final UserProvider users = mock(UserProvider.class);
    private final RegistrationAdapter adapter = new RegistrationAdapter(events, registrations, users);
    private final UUID eventId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @Test void mainListUsesRegistrationIdsAndUserNames() {
        when(registrations.getMainListUserIds(eventId)).thenReturn(List.of(userId));
        when(users.findUser(userId)).thenReturn(Optional.of(
                new UserInfo(userId, "anna", "Anna", "Kowalska", "participant")));
        assertThat(adapter.mainList(eventId)).containsExactly(new Participant(userId, "Anna Kowalska"));
        verify(events).get(eventId);
    }

    @Test void missingNamesFallBackToUsername() {
        when(registrations.getMainListUserIds(eventId)).thenReturn(List.of(userId));
        when(users.findUser(userId)).thenReturn(Optional.of(
                new UserInfo(userId, "anna", null, " ", "participant")));
        assertThat(adapter.mainList(eventId)).containsExactly(new Participant(userId, "anna"));
    }

    @Test void missingUserDoesNotSilentlyRemoveRegisteredParticipant() {
        when(registrations.getMainListUserIds(eventId)).thenReturn(List.of(userId));
        assertThatThrownBy(() -> adapter.mainList(eventId)).isInstanceOfSatisfying(
                AttendanceException.class, error -> assertThat(error.code()).isEqualTo("PARTICIPANT_USER_NOT_FOUND"));
    }

    @Test void historyKeepsExistingStubBehavior() {
        when(registrations.getMainListUserIds(eventId)).thenReturn(List.of(userId));
        when(users.findUser(userId)).thenReturn(Optional.of(
                new UserInfo(userId, "anna", "Anna", "Kowalska", "participant")));
        assertThat(adapter.historicalMainList(eventId, LocalDate.of(2026, 12, 3)))
                .containsExactly(new Participant(userId, "Anna Kowalska"));
        assertThat(adapter.historicalEventIds(RegistrationAdapter.PARTICIPANT_ID))
                .containsExactly(RegistrationAdapter.EVENT_ID);
        assertThat(adapter.historicalEventIds(userId)).isEmpty();
    }
}
