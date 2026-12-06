package pl.io.backend.registration.exception;

public class RegistrationAccessDeniedException extends RegistrationException {
    public RegistrationAccessDeniedException(String message) {
        super(message);
    }
}
