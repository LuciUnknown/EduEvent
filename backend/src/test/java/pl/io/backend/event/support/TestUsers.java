package pl.io.backend.event.support;

import org.springframework.stereotype.Component;
import pl.io.backend.users.dto.users.CreateUserRequest;
import pl.io.backend.users.services.UserService;

import java.util.UUID;

@Component
public class TestUsers {

    private final UserService userService;

    public TestUsers(UserService userService) {
        this.userService = userService;
    }

    public UUID organizer() {
        return create("organizer");
    }

    public UUID admin() {
        return create("admin");
    }

    public UUID participant() {
        return create("participant");
    }

    private UUID create(String type) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        CreateUserRequest request = new CreateUserRequest();
        request.username = type + "_" + suffix;
        request.type = type;
        request.firstName = "Jan";
        request.lastName = "Testowy";
        request.email = type + "_" + suffix + "@test.pl";
        request.password = "haslo123";
        return userService.save(request).getId();
    }
}