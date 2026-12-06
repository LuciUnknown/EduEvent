package pl.io.backend.registration.exception;

public class UnauthenticatedException extends RegistrationException {
    public UnauthenticatedException(String message) {
        super(message);
    }
}
