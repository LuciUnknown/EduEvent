package pl.io.backend.catalog.api.dto;

import java.time.Instant;
import java.util.UUID;

public record EventCardDTO(
        UUID eventId,
        String name,
        Instant startDate,
        Instant endDate,
        String categoryName,
        String placeName,
        String ownerName,
        String bannerUrl,
        AvailabilityDTO availability,
        boolean favorite
) {
}
