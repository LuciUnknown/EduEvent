package pl.io.backend.registration.exception;

import java.util.UUID;

public class UserNotFoundException extends RegistrationException {
    public UserNotFoundException(UUID userId) {
        super("User %s not found".formatted(userId));
    }
}
