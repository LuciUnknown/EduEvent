package pl.io.backend.catalog.service;

import org.junit.jupiter.api.Test;
import pl.io.backend.catalog.api.dto.AvailabilityDTO;
import pl.io.backend.catalog.api.dto.EventCardDTO;
import pl.io.backend.catalog.api.dto.SortCriteria;
import pl.io.backend.catalog.enums.AvailabilityStatus;
import pl.io.backend.catalog.enums.SortField;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SortServiceTest {

    private final SortService service = new SortService();

    @Test
    void sortsByNameIgnoringCase() {
        List<EventCardDTO> sorted = service.sort(
                List.of(card("Delta"), card("alpha"), card("Beta")),
                new SortCriteria(SortField.ALPHABETICAL, true));

        assertThat(sorted).extracting(EventCardDTO::name).containsExactly("alpha", "Beta", "Delta");
    }

    @Test
    void descendingReversesOrder() {
        List<EventCardDTO> sorted = service.sort(
                List.of(card("A"), card("B")),
                new SortCriteria(SortField.ALPHABETICAL, false));

        assertThat(sorted).extracting(EventCardDTO::name).containsExactly("B", "A");
    }

    @Test
    void sortsByAvailabilityWithMostFreePlacesFirst() {
        List<EventCardDTO> sorted = service.sort(
                List.of(cardWithFree(2), cardWithFree(20), cardWithFree(0)),
                new SortCriteria(SortField.AVAILABILITY, true));

        assertThat(sorted).extracting(card -> card.availability().free()).containsExactly(20, 2, 0);
    }

    @Test
    void noSortKeepsInputOrder() {
        List<EventCardDTO> sorted = service.sort(List.of(card("B"), card("A")), SortCriteria.none());

        assertThat(sorted).extracting(EventCardDTO::name).containsExactly("B", "A");
    }

    private EventCardDTO card(String name) {
        return new EventCardDTO(UUID.randomUUID(), name, Instant.parse("2026-01-01T00:00:00Z"),
                Instant.parse("2026-01-01T02:00:00Z"), null, null, null, null,
                new AvailabilityDTO(10, 0, 10, AvailabilityStatus.AVAILABLE), false);
    }

    private EventCardDTO cardWithFree(int free) {
        AvailabilityStatus status = free == 0 ? AvailabilityStatus.FULL : AvailabilityStatus.AVAILABLE;
        return new EventCardDTO(UUID.randomUUID(), "Wydarzenie", Instant.parse("2026-01-01T00:00:00Z"),
                Instant.parse("2026-01-01T02:00:00Z"), null, null, null, null,
                new AvailabilityDTO(free, 0, free, status), false);
    }
}
