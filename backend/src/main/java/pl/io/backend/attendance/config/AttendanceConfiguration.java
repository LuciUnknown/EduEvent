package pl.io.backend.attendance.config;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import pl.io.backend.attendance.application.AttendanceException;
import pl.io.backend.attendance.application.port.EventProviderInt;
import pl.io.backend.attendance.application.port.IdentityProvider;
import pl.io.backend.attendance.application.port.RegistrationProvider;
import pl.io.backend.attendance.application.port.model.Participant;

import static pl.io.backend.attendance.application.AttendanceException.Kind.DEPENDENCY_UNAVAILABLE;
import static pl.io.backend.attendance.application.AttendanceException.Kind.UNAUTHENTICATED;

/** Applied after application beans, so real integrations and a custom clock take precedence. */
@AutoConfiguration
public class AttendanceConfiguration {
    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock attendanceClock() { return Clock.systemUTC(); }

    @Bean
    @Profile("!dev")
    @ConditionalOnMissingBean(IdentityProvider.class)
    IdentityProvider unavailableIdentity() {
        return () -> { throw new AttendanceException(UNAUTHENTICATED, "AUTHENTICATION_REQUIRED",
                "Identity integration is not configured"); };
    }

    @Bean
    @Profile("!dev")
    @ConditionalOnMissingBean(EventProviderInt.class)
    EventProviderInt unavailableEvents() {
        return id -> { throw unavailable(); };
    }

    @Bean
    @Profile("!dev")
    @ConditionalOnMissingBean(RegistrationProvider.class)
    RegistrationProvider unavailableRegistrations() {
        return new RegistrationProvider() {
            public List<Participant> mainList(UUID eventId) { throw unavailable(); }
            public List<Participant> historicalMainList(UUID eventId, LocalDate date) { throw unavailable(); }
            public List<UUID> historicalEventIds(UUID userId) { throw unavailable(); }
        };
    }

    private static AttendanceException unavailable() {
        return new AttendanceException(DEPENDENCY_UNAVAILABLE, "INTEGRATION_UNAVAILABLE",
                "Required module integration is not configured");
    }
}
