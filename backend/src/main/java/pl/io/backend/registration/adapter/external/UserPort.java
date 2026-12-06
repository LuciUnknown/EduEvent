package pl.io.backend.registration.adapter.external;

import java.util.Optional;
import java.util.UUID;

public interface UserPort {
    Optional<UserSummary> getCurrentUser();

    Optional<UserSummary> findUser(UUID userId);

    boolean exists(UUID userId);

    record UserSummary(
            UUID id,
            String username,
            String firstName,
            String lastName,
            String role
    ) {
        public String displayName() {
            String fullName = ((firstName == null ? "" : firstName.trim()) + " "
                    + (lastName == null ? "" : lastName.trim())).trim();
            if (!fullName.isEmpty()) {
                return fullName;
            }
            if (username != null && !username.isBlank()) {
                return username;
            }
            return id != null ? id.toString() : "";
        }

        public boolean isAdmin() {
            return role != null && role.equalsIgnoreCase("admin");
        }

        public boolean isOrganizer() {
            return role != null && role.equalsIgnoreCase("organizer");
        }
    }
}
