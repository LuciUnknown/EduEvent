package pl.io.backend.registration.adapter.external;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.io.backend.notifications.integration.NotificationSender;
import pl.io.backend.notifications.model.NotificationType;

import java.util.Objects;
import java.util.UUID;

@Component
@Transactional(propagation = Propagation.REQUIRES_NEW)
public class RegistrationNotificationAdapter implements NotificationPort {

    private final NotificationSender notificationSender;

    public RegistrationNotificationAdapter(NotificationSender notificationSender) {
        this.notificationSender = notificationSender;
    }

    @Override
    public void sendMainListConfirmation(UUID userId, UUID eventId) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(eventId, "eventId must not be null");

        notificationSender.sendNotification(
                eventId,
                userId,
                NotificationType.REGISTRATION_CONFIRMED.name(),
                "Zostałeś zapisany na listę główną wydarzenia."
        );
    }

    @Override
    public void sendWaitingListConfirmation(UUID userId, UUID eventId, int queuePosition) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(eventId, "eventId must not be null");

        notificationSender.sendNotification(
                eventId,
                userId,
                NotificationType.REGISTRATION_CONFIRMED.name(),
                "Zostałeś wpisany na listę rezerwową wydarzenia (pozycja w kolejce: %d).".formatted(queuePosition)
        );
    }

    @Override
    public void sendPromotionNotification(UUID userId, UUID eventId) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(eventId, "eventId must not be null");

        notificationSender.sendNotification(
                eventId,
                userId,
                NotificationType.PROMOTED_FROM_WAITLIST.name(),
                "Zostałeś przeniesiony z listy rezerwowej na listę główną wydarzenia."
        );
    }
}
