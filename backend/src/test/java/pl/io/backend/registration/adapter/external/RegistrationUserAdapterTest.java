package pl.io.backend.registration.adapter.external;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.io.backend.users.api.AuthorizationProvider;
import pl.io.backend.users.api.UserInfo;
import pl.io.backend.users.api.UserProvider;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegistrationUserAdapterTest {

    @Mock
    private AuthorizationProvider authorizationProvider;

    @Mock
    private UserProvider userProvider;

    @InjectMocks
    private RegistrationUserAdapter adapter;

    @Test
    void shouldReturnCurrentAuthenticatedUserSummary() {
        UUID userId = UUID.randomUUID();
        when(authorizationProvider.getCurrentUser())
                .thenReturn(Optional.of(new UserInfo(userId, "jkowalski", "Jan", "Kowalski", "organizer")));

        Optional<UserPort.UserSummary> result = adapter.getCurrentUser();

        assertThat(result).isPresent();
        assertThat(result.get().id()).isEqualTo(userId);
        assertThat(result.get().displayName()).isEqualTo("Jan Kowalski");
        assertThat(result.get().isOrganizer()).isTrue();
        assertThat(result.get().isAdmin()).isFalse();
    }

    @Test
    void shouldReturnEmptyWhenNoUserIsAuthenticated() {
        when(authorizationProvider.getCurrentUser()).thenReturn(Optional.empty());

        assertThat(adapter.getCurrentUser()).isEmpty();
    }

    @Test
    void shouldFindUserByIdAndFallbackDisplayNameToUsername() {
        UUID userId = UUID.randomUUID();
        when(userProvider.findUser(userId))
                .thenReturn(Optional.of(new UserInfo(userId, "admin01", null, "", "admin")));

        Optional<UserPort.UserSummary> result = adapter.findUser(userId);

        assertThat(result).isPresent();
        assertThat(result.get().displayName()).isEqualTo("admin01");
        assertThat(result.get().isAdmin()).isTrue();
    }

    @Test
    void shouldCheckUserExistence() {
        UUID userId = UUID.randomUUID();
        when(userProvider.exists(userId)).thenReturn(true);

        assertThat(adapter.exists(userId)).isTrue();
    }

    @Test
    void shouldRejectNullUserId() {
        assertThatThrownBy(() -> adapter.findUser(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.exists(null)).isInstanceOf(NullPointerException.class);
    }
}
