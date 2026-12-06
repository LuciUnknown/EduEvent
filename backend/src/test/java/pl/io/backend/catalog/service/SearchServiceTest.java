package pl.io.backend.catalog.service;

import org.junit.jupiter.api.Test;
import pl.io.backend.catalog.api.dto.CatalogFilter;
import pl.io.backend.catalog.api.dto.SearchRequestDTO;
import pl.io.backend.event.domain.enums.EventStatus;
import pl.io.backend.event.integration.provided.EventFilter;
import pl.io.backend.event.integration.provided.EventInfo;
import pl.io.backend.event.integration.provided.EventProvider;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SearchServiceTest {

    private final FakeEventProvider provider = new FakeEventProvider();
    private final SearchService service = new SearchService(provider);

    @Test
    void emptyRequestReturnsAllEvents() {
        List<EventInfo> result = service.search(SearchRequestDTO.empty());

        assertThat(result).hasSize(3);
    }

    @Test
    void shortQueryDoesNotFilter() {
        List<EventInfo> result = service.search(new SearchRequestDTO("ko", CatalogFilter.none(), null));

        assertThat(result).hasSize(3);
    }

    @Test
    void queryFromThreeCharactersFiltersByNameIgnoringCase() {
        List<EventInfo> result = service.search(new SearchRequestDTO("KON", CatalogFilter.none(), null));

        assertThat(result).extracting(EventInfo::name).containsExactly("Konferencja");
    }

    @Test
    void dateFilterIsPassedToEventModule() {
        CatalogFilter filter = new CatalogFilter(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 20),
                null, null, null);

        service.search(new SearchRequestDTO(null, filter, null));

        assertThat(provider.lastFilter.from()).isNotNull();
        assertThat(provider.lastFilter.to()).isNotNull();
    }

    @Test
    void categoryAndOrganizerFiltersArePassedTogether() {
        UUID category = UUID.randomUUID();
        UUID organizer = UUID.randomUUID();
        CatalogFilter filter = new CatalogFilter(null, null, category, organizer, null);

        service.search(new SearchRequestDTO(null, filter, null));

        assertThat(provider.lastFilter.categoryId()).isEqualTo(category);
        assertThat(provider.lastFilter.ownerId()).isEqualTo(organizer);
    }

    @Test
    void normalizeRemovesSpacesAndLowercases() {
        assertThat(service.normalize("  Kolokwium ")).isEqualTo("kolokwium");
        assertThat(service.normalize("   ")).isNull();
        assertThat(service.normalize(null)).isNull();
    }

    // implementacja modulu wydarzen do testow
    private static class FakeEventProvider implements EventProvider {

        private final List<EventInfo> events = List.of(
                event("Konferencja"),
                event("Warsztaty"),
                event("Kolokwium")
        );
        private EventFilter lastFilter;

        @Override
        public EventInfo getEvent(UUID eventId) {
            return events.stream().filter(e -> e.id().equals(eventId)).findFirst().orElse(null);
        }

        @Override
        public List<EventInfo> getEvents(EventFilter filters) {
            this.lastFilter = filters == null ? EventFilter.none() : filters;
            return events;
        }

        private static EventInfo event(String name) {
            Instant start = Instant.parse("2026-03-10T09:00:00Z");
            return new EventInfo(UUID.randomUUID(), name, null, null, 10, start,
                    start.plus(Duration.ofHours(2)), UUID.randomUUID(), EventStatus.PUBLISHED,
                    UUID.randomUUID(), "Aula", "ul. Przykladowa 1", Set.of(), List.of(), List.of());
        }
    }
}
