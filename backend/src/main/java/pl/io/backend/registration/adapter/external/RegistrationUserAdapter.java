package pl.io.backend.registration.adapter.external;

import org.springframework.stereotype.Component;
import pl.io.backend.users.api.AuthorizationProvider;
import pl.io.backend.users.api.UserInfo;
import pl.io.backend.users.api.UserProvider;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Component
public class RegistrationUserAdapter implements UserPort {

    private final AuthorizationProvider authorizationProvider;
    private final UserProvider userProvider;

    public RegistrationUserAdapter(AuthorizationProvider authorizationProvider, UserProvider userProvider) {
        this.authorizationProvider = authorizationProvider;
        this.userProvider = userProvider;
    }

    @Override
    public Optional<UserSummary> getCurrentUser() {
        return authorizationProvider.getCurrentUser().map(RegistrationUserAdapter::toUserSummary);
    }

    @Override
    public Optional<UserSummary> findUser(UUID userId) {
        Objects.requireNonNull(userId, "userId must not be null");
        return userProvider.findUser(userId).map(RegistrationUserAdapter::toUserSummary);
    }

    @Override
    public boolean exists(UUID userId) {
        Objects.requireNonNull(userId, "userId must not be null");
        return userProvider.exists(userId);
    }

    private static UserSummary toUserSummary(UserInfo info) {
        return new UserSummary(
                info.id(),
                info.username(),
                info.firstName(),
                info.lastName(),
                info.role()
        );
    }
}
