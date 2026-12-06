package pl.io.backend.catalog.service;

import org.springframework.stereotype.Service;
import pl.io.backend.catalog.api.dto.AvailabilityDTO;
import pl.io.backend.catalog.enums.AvailabilityStatus;
import pl.io.backend.catalog.integration.required.ReservationReader;
import pl.io.backend.catalog.integration.required.ReservationType;
import pl.io.backend.event.integration.provided.EventInfo;

@Service
public class AvailabilityService {

    // Powyżej tego udziału miejsc wydarzenie oznacza się jako "kończy się"
    public static final double ALMOST_FULL_THRESHOLD = 0.9;
    private final ReservationReader reservationReader;

    public AvailabilityService(ReservationReader reservationReader) {
        this.reservationReader = reservationReader;
    }

    public AvailabilityDTO compute(EventInfo event) {
        int taken = reservationReader.countReservations(event.id(), ReservationType.MAIN_LIST);
        return compute(event.limit(), taken);
    }

    public AvailabilityDTO compute(int limit, int taken) {
        int free = Math.max(0, limit - taken);
        return new AvailabilityDTO(limit, taken, free, statusFor(taken, limit));
    }

    public AvailabilityStatus statusFor(int taken, int limit) {
        if (limit <= 0 || taken >= limit) {
            return AvailabilityStatus.FULL;
        }
        double usedPart = (double) taken / limit;
        if (usedPart >= ALMOST_FULL_THRESHOLD) {
            return AvailabilityStatus.ALMOST_FULL;
        }
        return AvailabilityStatus.AVAILABLE;
    }
}
