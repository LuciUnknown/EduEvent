package pl.io.backend.registration.dto;

import java.time.Instant;
import java.util.UUID;

public record RegistrationHistoryFilter(
        UUID userId,
        UUID eventId,
        Instant from,
        Instant to
) {
    public RegistrationHistoryFilter {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Filter 'from' must not be after 'to'");
        }
    }

    public static RegistrationHistoryFilter none() {
        return new RegistrationHistoryFilter(null, null, null, null);
    }

    public static RegistrationHistoryFilter byUserId(UUID userId) {
        return new RegistrationHistoryFilter(userId, null, null, null);
    }

    public static RegistrationHistoryFilter byEventId(UUID eventId) {
        return new RegistrationHistoryFilter(null, eventId, null, null);
    }

    public static RegistrationHistoryFilter byDateRange(Instant from, Instant to) {
        return new RegistrationHistoryFilter(null, null, from, to);
    }
}
