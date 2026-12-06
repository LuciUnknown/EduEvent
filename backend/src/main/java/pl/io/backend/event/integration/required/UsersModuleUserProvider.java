package pl.io.backend.event.integration.required;

import org.springframework.stereotype.Component;
import java.util.UUID;

@Component
public class UsersModuleUserProvider implements UserProvider {

    private final pl.io.backend.users.api.UserProvider users;

    public UsersModuleUserProvider(pl.io.backend.users.api.UserProvider users) {
        this.users = users;
    }

    @Override
    public boolean hasRole(UUID userId, String role) {
        if (userId == null || role == null) return false;
        return users.findUser(userId)
                .map(user -> role.equalsIgnoreCase(user.role()))
                .orElse(false);
    }
}