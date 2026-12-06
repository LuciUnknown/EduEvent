package pl.io.backend.event.integration.required;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pl.io.backend.notifications.model.NotificationType;
import pl.io.backend.registration.adapter.internal.RegistrationQueryPort;
import java.util.UUID;

@Component
public class NotificationsModuleSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(NotificationsModuleSender.class);
    private final pl.io.backend.notifications.integration.NotificationSender notifications;
    private final RegistrationQueryPort registrations;

    public NotificationsModuleSender(pl.io.backend.notifications.integration.NotificationSender notifications,
                                     RegistrationQueryPort registrations) {
        this.notifications = notifications;
        this.registrations = registrations;
    }

    @Override
    public void sendNotification(UUID eventId, EventNotificationType type, String message) {
        NotificationType notificationType = switch (type) {
            case EVENT_CANCELLED -> NotificationType.EVENT_CANCELLED;
            case EVENT_RESCHEDULED -> NotificationType.DATE_TIME_CHANGED;
        };
        for (UUID userId : registrations.getMainListUserIds(eventId)) {
            try {
                notifications.sendNotification(eventId, userId, notificationType.name(), message);
            } catch (RuntimeException e) {
                log.warn("Nie udało się wysłać powiadomienia: wydarzenie={} użytkownik={}", eventId, userId, e);
            }
        }
    }
}