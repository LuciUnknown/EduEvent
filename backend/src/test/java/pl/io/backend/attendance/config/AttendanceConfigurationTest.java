package pl.io.backend.attendance.config;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pl.io.backend.attendance.application.AttendanceException;
import pl.io.backend.attendance.application.port.EventProviderInt;
import pl.io.backend.attendance.application.port.IdentityProvider;
import pl.io.backend.attendance.application.port.RegistrationProvider;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AttendanceConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AttendanceConfiguration.class));

    @Test void defaultsFailClosedWithoutRealIntegrations() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(Clock.class).hasSingleBean(IdentityProvider.class)
                    .hasSingleBean(EventProviderInt.class).hasSingleBean(RegistrationProvider.class);
            assertThatThrownBy(() -> context.getBean(IdentityProvider.class).currentActor())
                    .isInstanceOfSatisfying(AttendanceException.class,
                            e -> assertThat(e.kind()).isEqualTo(AttendanceException.Kind.UNAUTHENTICATED));
            assertThatThrownBy(() -> context.getBean(EventProviderInt.class).get(UUID.randomUUID()))
                    .isInstanceOfSatisfying(AttendanceException.class,
                            e -> assertThat(e.kind()).isEqualTo(AttendanceException.Kind.DEPENDENCY_UNAVAILABLE));
            assertThatThrownBy(() -> context.getBean(RegistrationProvider.class).mainList(UUID.randomUUID()))
                    .isInstanceOf(AttendanceException.class);
        });
    }

    @Test void customProvidersAndClockReplaceDefaultsWithoutPrimaryOrBeanOverriding() {
        IdentityProvider identity = mock(IdentityProvider.class);
        EventProviderInt events = mock(EventProviderInt.class);
        RegistrationProvider registrations = mock(RegistrationProvider.class);
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        runner.withBean(IdentityProvider.class, () -> identity)
                .withBean(EventProviderInt.class, () -> events)
                .withBean(RegistrationProvider.class, () -> registrations)
                .withBean(Clock.class, () -> clock)
                .run(context -> {
                    assertThat(context).hasSingleBean(Clock.class).hasSingleBean(IdentityProvider.class)
                            .hasSingleBean(EventProviderInt.class).hasSingleBean(RegistrationProvider.class);
                    assertThat(context.getBean(IdentityProvider.class)).isSameAs(identity);
                    assertThat(context.getBean(EventProviderInt.class)).isSameAs(events);
                    assertThat(context.getBean(RegistrationProvider.class)).isSameAs(registrations);
                    assertThat(context.getBean(Clock.class)).isSameAs(clock);
                });
    }

    @Test void devDoesNotInstallProductionFallbacks() {
        runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("dev"))
                .run(context -> assertThat(context).hasSingleBean(Clock.class)
                        .doesNotHaveBean(IdentityProvider.class).doesNotHaveBean(EventProviderInt.class)
                        .doesNotHaveBean(RegistrationProvider.class));
    }
}
