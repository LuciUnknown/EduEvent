package pl.io.backend.event;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import pl.io.backend.event.domain.Event;
import pl.io.backend.event.service.EventData;
import pl.io.backend.event.service.EventService;
import pl.io.backend.event.service.exception.EventAccessDeniedException;
import pl.io.backend.event.support.TestUsers;
import pl.io.backend.notifications.model.Notification;
import pl.io.backend.notifications.model.NotificationType;
import pl.io.backend.notifications.service.NotificationService;
import pl.io.backend.registration.service.RegistrationManager;
import pl.io.backend.event.domain.enums.EventStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class EventModuleIntegrationTest {

    @Autowired TestUsers users;
    @Autowired EventService eventService;
    @Autowired RegistrationManager registrationManager;
    @Autowired NotificationService notificationService;

    @Test
    void organizerAndAdminFromUsersModuleCanCreateEvents() {
        UUID organizer = users.organizer();
        UUID admin = users.admin();

        Event byOrganizer = eventService.createEvent(organizer, data(inThreeDays()));
        Event byAdmin = eventService.createEvent(admin, data(inThreeDays()));

        assertThat(byOrganizer.getOwnerId()).isEqualTo(organizer);
        assertThat(byAdmin.getOwnerId()).isEqualTo(admin);
    }

    @Test
    void unknownUserCannotCreateEvent() {
        assertThatThrownBy(() -> eventService.createEvent(UUID.randomUUID(), data(inThreeDays())))
                .isInstanceOf(EventAccessDeniedException.class);
    }

    @Test
    void participantCannotCreateEvent() {
        UUID participant = users.participant();

        assertThatThrownBy(() -> eventService.createEvent(participant, data(inThreeDays())))
                .isInstanceOf(EventAccessDeniedException.class);
    }

    @Test
    void cancellingEventNotifiesRegisteredParticipant() {
        UUID organizer = users.organizer();
        UUID participant = users.participant();
        Event event = eventService.createEvent(organizer, data(inThreeDays()));
        eventService.changeStatus(organizer, event.getId(), EventStatus.REGISTRATION_OPEN);
        registrationManager.registerParticipant(participant, event.getId());

        eventService.cancelEvent(organizer, event.getId());

        assertThat(notificationsFor(event.getId(), participant))
                .extracting(Notification::getType)
                .contains(NotificationType.EVENT_CANCELLED);
    }

    @Test
    void reschedulingNotifiesRegisteredParticipant() {
        UUID organizer = users.organizer();
        UUID participant = users.participant();
        Instant start = inThreeDays();
        Event event = eventService.createEvent(organizer, data(start));
        eventService.changeStatus(organizer, event.getId(), EventStatus.REGISTRATION_OPEN);
        registrationManager.registerParticipant(participant, event.getId());

        eventService.updateEvent(organizer, event.getId(), data(start.plus(Duration.ofDays(1))));

        assertThat(notificationsFor(event.getId(), participant))
                .extracting(Notification::getType)
                .contains(NotificationType.DATE_TIME_CHANGED);
    }

    private List<Notification> notificationsFor(UUID eventId, UUID userId) {
        return notificationService.getNotifications().stream()
                .filter(n -> eventId.equals(n.getEventId()) && userId.equals(n.getUserId()))
                .toList();
    }

    private Instant inThreeDays() {
        return Instant.now().plus(Duration.ofDays(3));
    }

    private EventData data(Instant start) {
        return new EventData("Wykład", "opis", null, 30,
                start, start.plus(Duration.ofHours(2)), null, Set.of(), List.of());
    }
}