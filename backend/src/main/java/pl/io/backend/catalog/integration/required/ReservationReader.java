package pl.io.backend.catalog.integration.required;

import java.util.UUID;

public interface ReservationReader {

    int countReservations(UUID eventId, ReservationType type);
}
