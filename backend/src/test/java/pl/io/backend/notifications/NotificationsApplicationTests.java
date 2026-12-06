package pl.io.backend.notifications;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pl.io.backend.event.domain.Event;
import pl.io.backend.event.domain.enums.EventStatus;
import pl.io.backend.event.integration.provided.EventProvider;
import pl.io.backend.event.integration.required.UsersModuleUserProvider;
import pl.io.backend.event.repository.EventRepository;
import pl.io.backend.event.service.EventQueryService;
import pl.io.backend.notifications.model.Notification;
import pl.io.backend.notifications.model.NotificationType;
import pl.io.backend.notifications.repository.NotificationRepository;
import pl.io.backend.notifications.service.NotificationService;
import pl.io.backend.users.services.UserService;

@Testcontainers
@SpringBootTest
@Transactional
class NotificationsApplicationTests {
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000012");
    private static final String EVENT_NAME = "Przykładowe wydarzenie";

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private EventProvider eventProvider;

    @PersistenceContext
    private EntityManager entityManager;

    private Event event;

    @BeforeEach
    void saveEvent() {
        event = eventRepository.save(new Event(EVENT_NAME, 10, Instant.now(),
                Instant.now().plusSeconds(3600), USER_ID, EventStatus.PUBLISHED));
    }

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    }

    @Test
    void connectsToPostgresContainer() {
        assertThat(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).isEqualTo(1);
    }

    @Test
    void savesAndReadsNotificationFromDatabase() {
        Notification created = notificationService.sendNotification(
                event.getId(), "registration_confirmed", "  Zapisano na wydarzenie.  ");

        assertThat(created.getId()).isNotNull();
        assertThat(created.getCreatedAt()).isNotNull();
        assertThat(created.getType()).isEqualTo(NotificationType.REGISTRATION_CONFIRMED);
        assertThat(created.getMessage()).isEqualTo("Zapisano na wydarzenie.");

        entityManager.flush();
        entityManager.clear();

        Notification loaded = notificationService.getNotificationDetails(created.getId());

        assertThat(loaded.getEventId()).isEqualTo(event.getId());
        assertThat(loaded.getUserId()).isEqualTo(USER_ID);
        assertThat(loaded.getTitle()).isEqualTo("Potwierdzenie zapisu na wydarzenie: " + EVENT_NAME);
        assertThat(eventProvider.getEvent(event.getId()).name()).isEqualTo(EVENT_NAME);
        assertThat(loaded.isRead()).isTrue();

        entityManager.flush();
        entityManager.clear();
        assertThat(entityManager.find(Notification.class, created.getId()).isRead()).isTrue();
    }

    @Test
    void markAsReadPersistsReadState() {
        Notification created = notificationService.sendNotification(
                event.getId(), UUID.fromString("00000000-0000-0000-0000-000000000013"), "event_cancelled",
                "Wydarzenie odwołane.");
        entityManager.flush();
        entityManager.clear();

        notificationService.markAsRead(created.getId());
        entityManager.flush();
        entityManager.clear();

        assertThat(entityManager.find(Notification.class, created.getId()).isRead()).isTrue();
    }

    @Test
    void returnsNotificationsOrderedByCreationTimeDescending() {
        Notification older = notificationRepository.save(newNotification(
                LocalDateTime.of(2026, 1, 1, 10, 0)));
        Notification newer = notificationRepository.save(newNotification(
                LocalDateTime.of(2026, 1, 2, 10, 0)));
        entityManager.flush();
        entityManager.clear();

        List<Notification> notifications = notificationService.getNotifications();

        assertThat(notifications).extracting(Notification::getId)
                .containsExactly(newer.getId(), older.getId());
    }

    @Test
    void returnsNotificationsForAllUsers() {
        Notification ownNotification = notificationRepository.save(newNotification(LocalDateTime.now()));
        Notification otherUsersNotification = newNotification(LocalDateTime.now().plusSeconds(1));
        otherUsersNotification.setUserId(UUID.fromString("00000000-0000-0000-0000-000000000099"));
        notificationRepository.save(otherUsersNotification);
        entityManager.flush();
        entityManager.clear();

        List<Notification> notifications = notificationService.getNotifications();

        assertThat(notifications).extracting(Notification::getId)
                .containsExactly(otherUsersNotification.getId(), ownNotification.getId());
    }

    private Notification newNotification(LocalDateTime createdAt) {
        Notification notification = new Notification();
        notification.setEventId(event.getId());
        notification.setUserId(USER_ID);
        notification.setType(NotificationType.EVENT_CANCELLED);
        notification.setTitle("Test");
        notification.setMessage("Test message");
        notification.setCreatedAt(createdAt);
        return notification;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan(basePackages = {"pl.io.backend.event.domain", "pl.io.backend.notifications.model",
            "pl.io.backend.users.entities"})
    @EnableJpaRepositories(basePackages = {"pl.io.backend.event.repository", "pl.io.backend.users.repositories"})
    @ComponentScan(basePackages = "pl.io.backend.notifications")
    @Import({EventQueryService.class, UserService.class, UsersModuleUserProvider.class})
    static class TestApplication {

        @Bean
        PasswordEncoder passwordEncoder() {
            return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
        }
    }

}
