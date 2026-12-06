package pl.io.backend.catalog.api.dto;

import pl.io.backend.catalog.enums.AvailabilityStatus;

public record AvailabilityDTO(
        int limit,
        int taken,
        int free,
        AvailabilityStatus status
) {
}
