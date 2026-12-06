package pl.io.backend.registration.adapter.external;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.io.backend.notifications.integration.NotificationSender;
import pl.io.backend.notifications.model.NotificationType;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RegistrationNotificationAdapterTest {

    @Mock
    private NotificationSender notificationSender;

    @InjectMocks
    private RegistrationNotificationAdapter adapter;

    @Test
    void shouldSendMainListConfirmationViaNotificationSender() {
        UUID userId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        adapter.sendMainListConfirmation(userId, eventId);

        ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationSender).sendNotification(
                eq(eventId),
                eq(userId),
                eq(NotificationType.REGISTRATION_CONFIRMED.name()),
                messageCaptor.capture()
        );
        assertThat(messageCaptor.getValue()).contains("listę główną");
    }

    @Test
    void shouldSendWaitingListConfirmationWithQueuePosition() {
        UUID userId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        adapter.sendWaitingListConfirmation(userId, eventId, 3);

        ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationSender).sendNotification(
                eq(eventId),
                eq(userId),
                eq(NotificationType.REGISTRATION_CONFIRMED.name()),
                messageCaptor.capture()
        );
        assertThat(messageCaptor.getValue()).contains("listę rezerwową").contains("3");
    }

    @Test
    void shouldSendPromotionNotificationViaNotificationSender() {
        UUID userId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        adapter.sendPromotionNotification(userId, eventId);

        ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationSender).sendNotification(
                eq(eventId),
                eq(userId),
                eq(NotificationType.PROMOTED_FROM_WAITLIST.name()),
                messageCaptor.capture()
        );
        assertThat(messageCaptor.getValue()).contains("listy rezerwowej");
    }

    @Test
    void shouldRejectNullIds() {
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> adapter.sendMainListConfirmation(null, id)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.sendMainListConfirmation(id, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.sendWaitingListConfirmation(null, id, 1)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.sendWaitingListConfirmation(id, null, 1)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.sendPromotionNotification(null, id)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.sendPromotionNotification(id, null)).isInstanceOf(NullPointerException.class);
    }
}
