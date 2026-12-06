package pl.io.backend.registration.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import pl.io.backend.registration.adapter.external.CalendarPort;
import pl.io.backend.registration.adapter.external.EventPort;
import pl.io.backend.registration.adapter.external.NotificationPort;
import pl.io.backend.registration.adapter.external.UserPort;
import pl.io.backend.registration.domain.Registration;
import pl.io.backend.registration.domain.RegistrationStatus;
import pl.io.backend.registration.dto.RegistrationResponse;
import pl.io.backend.registration.exception.InvalidParticipantLimitException;
import pl.io.backend.registration.exception.RegistrationAccessDeniedException;
import pl.io.backend.registration.exception.RegistrationNotFoundException;
import pl.io.backend.registration.repository.RegistrationRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RegistrationManagerPromotionTest {

    @Mock
    private RegistrationRepository registrationRepository;

    @Mock
    private WaitingListManager waitingListManager;

    @Mock
    private EventPort eventPort;

    @Mock
    private CalendarPort calendarPort;

    @Mock
    private NotificationPort notificationPort;

    @Mock
    private UserPort userPort;

    @InjectMocks
    private RegistrationManager registrationManager;

    private Registration createRegistration(UUID id, UUID userId, UUID eventId, RegistrationStatus status, Instant createdAt) {
        Registration registration = new Registration(userId, eventId, status);
        ReflectionTestUtils.setField(registration, "id", id);
        ReflectionTestUtils.setField(registration, "createdAt", createdAt);
        return registration;
    }

    @Test
    @DisplayName("Should cancel MAIN_LIST registration and automatically promote first person from waiting list")
    void shouldCancelMainListRegistrationAndAutoPromoteFirstInQueue() {
        UUID eventId = UUID.randomUUID();
        UUID cancellingUserId = UUID.randomUUID();
        UUID promotedUserId = UUID.randomUUID();

        Registration cancellingReg = createRegistration(UUID.randomUUID(), cancellingUserId, eventId, RegistrationStatus.MAIN_LIST, Instant.parse("2026-12-05T09:00:00Z"));
        Registration promotedReg = createRegistration(UUID.randomUUID(), promotedUserId, eventId, RegistrationStatus.MAIN_LIST, Instant.parse("2026-12-05T09:05:00Z"));

        when(registrationRepository.findActiveByEventAndUser(eventId, cancellingUserId))
                .thenReturn(Optional.of(cancellingReg));
        when(waitingListManager.popNextInQueue(eventId))
                .thenReturn(Optional.of(promotedReg));

        boolean result = registrationManager.cancelRegistration(cancellingUserId, eventId);

        assertThat(result).isTrue();
        assertThat(cancellingReg.getStatus()).isEqualTo(RegistrationStatus.CANCELLED);

        verify(registrationRepository).save(cancellingReg);
        verify(calendarPort).removeScheduleEntry(cancellingUserId, eventId);
        verify(waitingListManager).popNextInQueue(eventId);
        verify(calendarPort).addScheduleEntry(promotedUserId, eventId);
        verify(notificationPort).sendPromotionNotification(promotedUserId, eventId);
    }

    @Test
    @DisplayName("Should cancel MAIN_LIST registration without promoting anyone when waiting list is empty")
    void shouldCancelMainListRegistrationWhenQueueIsEmpty() {
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Registration cancellingReg = createRegistration(UUID.randomUUID(), userId, eventId, RegistrationStatus.MAIN_LIST, Instant.now());

        when(registrationRepository.findActiveByEventAndUser(eventId, userId))
                .thenReturn(Optional.of(cancellingReg));
        when(waitingListManager.popNextInQueue(eventId))
                .thenReturn(Optional.empty());

        boolean result = registrationManager.cancelRegistration(userId, eventId);

        assertThat(result).isTrue();
        assertThat(cancellingReg.getStatus()).isEqualTo(RegistrationStatus.CANCELLED);

        verify(registrationRepository).save(cancellingReg);
        verify(calendarPort).removeScheduleEntry(userId, eventId);
        verify(waitingListManager).popNextInQueue(eventId);
        verify(calendarPort, never()).addScheduleEntry(any(), any());
        verifyNoInteractions(notificationPort);
    }

    @Test
    @DisplayName("Should cancel WAITING_LIST registration without touching calendar or promoting anyone")
    void shouldCancelWaitingListRegistrationWithoutPromotion() {
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Registration waitingReg = createRegistration(UUID.randomUUID(), userId, eventId, RegistrationStatus.WAITING_LIST, Instant.now());

        when(registrationRepository.findActiveByEventAndUser(eventId, userId))
                .thenReturn(Optional.of(waitingReg));

        boolean result = registrationManager.cancelRegistration(userId, eventId);

        assertThat(result).isTrue();
        assertThat(waitingReg.getStatus()).isEqualTo(RegistrationStatus.CANCELLED);

        verify(registrationRepository).save(waitingReg);
        verifyNoInteractions(calendarPort, waitingListManager, notificationPort);
    }

    @Test
    @DisplayName("Should throw RegistrationNotFoundException when no active registration exists")
    void shouldThrowWhenCancellingNonExistentRegistration() {
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        when(registrationRepository.findActiveByEventAndUser(eventId, userId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> registrationManager.cancelRegistration(userId, eventId))
                .isInstanceOf(RegistrationNotFoundException.class);

        verifyNoInteractions(calendarPort, waitingListManager, notificationPort);
    }

    @Test
    @DisplayName("Should not fail cancellation and promotion when notification service throws exception")
    void shouldContinueCancellationWhenNotificationFails() {
        UUID eventId = UUID.randomUUID();
        UUID cancellingUserId = UUID.randomUUID();
        UUID promotedUserId = UUID.randomUUID();

        Registration cancellingReg = createRegistration(UUID.randomUUID(), cancellingUserId, eventId, RegistrationStatus.MAIN_LIST, Instant.now());
        Registration promotedReg = createRegistration(UUID.randomUUID(), promotedUserId, eventId, RegistrationStatus.MAIN_LIST, Instant.now());

        when(registrationRepository.findActiveByEventAndUser(eventId, cancellingUserId))
                .thenReturn(Optional.of(cancellingReg));
        when(waitingListManager.popNextInQueue(eventId))
                .thenReturn(Optional.of(promotedReg));
        doThrow(new RuntimeException("SMTP server down"))
                .when(notificationPort).sendPromotionNotification(promotedUserId, eventId);

        boolean result = registrationManager.cancelRegistration(cancellingUserId, eventId);

        assertThat(result).isTrue();
        assertThat(cancellingReg.getStatus()).isEqualTo(RegistrationStatus.CANCELLED);
        verify(calendarPort).addScheduleEntry(promotedUserId, eventId);
    }

    @Test
    @DisplayName("Should register participant on WAITING_LIST with queue position when event is full")
    void shouldPlaceParticipantOnWaitingListWhenEventIsFull() {
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Registration waitingReg = createRegistration(UUID.randomUUID(), userId, eventId, RegistrationStatus.WAITING_LIST, Instant.now());

        when(userPort.exists(userId)).thenReturn(true);
        when(eventPort.isRegistrationOpen(eventId)).thenReturn(true);
        when(registrationRepository.findActiveByEventAndUser(eventId, userId)).thenReturn(Optional.empty());
        when(eventPort.getParticipantLimit(eventId)).thenReturn(2);
        when(registrationRepository.countByEventIdAndStatus(eventId, RegistrationStatus.MAIN_LIST)).thenReturn(2L);
        when(waitingListManager.addToWaitingList(userId, eventId)).thenReturn(waitingReg);
        when(waitingListManager.getQueuePosition(waitingReg)).thenReturn(3);

        RegistrationResponse response = registrationManager.registerParticipant(userId, eventId);

        assertThat(response.status()).isEqualTo(RegistrationStatus.WAITING_LIST);
        assertThat(response.queuePosition()).isEqualTo(3);
        verify(waitingListManager).addToWaitingList(userId, eventId);
        verifyNoInteractions(calendarPort);
        verify(notificationPort).sendWaitingListConfirmation(userId, eventId, 3);
    }

    @Test
    @DisplayName("Should promote waiting participants in FIFO order when participant limit increases")
    void shouldPromoteWaitingParticipantsWhenLimitIncreases() {
        UUID eventId = UUID.randomUUID();
        UUID firstPromotedUser = UUID.randomUUID();
        UUID secondPromotedUser = UUID.randomUUID();

        Registration firstPromoted = createRegistration(UUID.randomUUID(), firstPromotedUser, eventId, RegistrationStatus.MAIN_LIST, Instant.parse("2026-12-05T08:00:00Z"));
        Registration secondPromoted = createRegistration(UUID.randomUUID(), secondPromotedUser, eventId, RegistrationStatus.MAIN_LIST, Instant.parse("2026-12-05T08:01:00Z"));

        when(registrationRepository.countByEventIdAndStatus(eventId, RegistrationStatus.MAIN_LIST)).thenReturn(2L);
        when(waitingListManager.popNextInQueue(eventId))
                .thenReturn(Optional.of(firstPromoted))
                .thenReturn(Optional.of(secondPromoted))
                .thenReturn(Optional.empty());

        int promotedCount = registrationManager.onParticipantLimitIncreased(eventId, 5);

        assertThat(promotedCount).isEqualTo(2);
        verify(waitingListManager, times(3)).popNextInQueue(eventId);
        verify(calendarPort).addScheduleEntry(firstPromotedUser, eventId);
        verify(calendarPort).addScheduleEntry(secondPromotedUser, eventId);
        verify(notificationPort).sendPromotionNotification(firstPromotedUser, eventId);
        verify(notificationPort).sendPromotionNotification(secondPromotedUser, eventId);
    }

    @Test
    @DisplayName("Should throw InvalidParticipantLimitException when new limit is negative")
    void shouldThrowWhenNewLimitIsNegative() {
        UUID eventId = UUID.randomUUID();

        assertThatThrownBy(() -> registrationManager.onParticipantLimitIncreased(eventId, -1))
                .isInstanceOf(InvalidParticipantLimitException.class);

        verifyNoInteractions(registrationRepository, waitingListManager, calendarPort, notificationPort);
    }

    @Test
    @DisplayName("Should deny seat limit increase for participant role")
    void shouldDenyLimitIncreaseForParticipant() {
        UUID actorId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        when(userPort.findUser(actorId))
                .thenReturn(Optional.of(new UserPort.UserSummary(actorId, "user1", "Jan", "Nowak", "participant")));

        assertThatThrownBy(() -> registrationManager.onParticipantLimitIncreased(actorId, eventId, 10))
                .isInstanceOf(RegistrationAccessDeniedException.class);
    }

    @Test
    @DisplayName("Should deny seat limit increase for organizer who does not own event")
    void shouldDenyLimitIncreaseForNonOwnerOrganizer() {
        UUID actorId = UUID.randomUUID();
        UUID otherOwnerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        when(userPort.findUser(actorId))
                .thenReturn(Optional.of(new UserPort.UserSummary(actorId, "org1", "Anna", "Kowalska", "organizer")));
        when(eventPort.getEventOwnerId(eventId)).thenReturn(Optional.of(otherOwnerId));

        assertThatThrownBy(() -> registrationManager.onParticipantLimitIncreased(actorId, eventId, 10))
                .isInstanceOf(RegistrationAccessDeniedException.class);
    }
}
