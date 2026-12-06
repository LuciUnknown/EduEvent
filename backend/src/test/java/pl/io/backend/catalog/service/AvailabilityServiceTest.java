package pl.io.backend.catalog.service;

import org.junit.jupiter.api.Test;
import pl.io.backend.catalog.api.dto.AvailabilityDTO;
import pl.io.backend.catalog.enums.AvailabilityStatus;

import static org.assertj.core.api.Assertions.assertThat;

class AvailabilityServiceTest {

    private final AvailabilityService service = new AvailabilityService((eventId, type) -> 0);

    @Test
    void emptyEventIsAvailable() {
        AvailabilityDTO availability = service.compute(10, 0);

        assertThat(availability.free()).isEqualTo(10);
        assertThat(availability.status()).isEqualTo(AvailabilityStatus.AVAILABLE);
    }

    @Test
    void ninetyPercentIsAlmostFull() {
        AvailabilityDTO availability = service.compute(10, 9);

        assertThat(availability.free()).isEqualTo(1);
        assertThat(availability.status()).isEqualTo(AvailabilityStatus.ALMOST_FULL);
    }

    @Test
    void moreTakenThanLimitIsFullAndFreeIsNotNegative() {
        AvailabilityDTO availability = service.compute(10, 12);

        assertThat(availability.free()).isZero();
        assertThat(availability.status()).isEqualTo(AvailabilityStatus.FULL);
    }

    @Test
    void zeroLimitMeansFull() {
        assertThat(service.statusFor(0, 0)).isEqualTo(AvailabilityStatus.FULL);
    }
}
