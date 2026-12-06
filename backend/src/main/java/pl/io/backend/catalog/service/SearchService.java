package pl.io.backend.catalog.service;

import org.springframework.stereotype.Service;
import pl.io.backend.catalog.api.dto.CatalogFilter;
import pl.io.backend.catalog.api.dto.SearchRequestDTO;
import pl.io.backend.event.integration.provided.EventFilter;
import pl.io.backend.event.integration.provided.EventInfo;
import pl.io.backend.event.integration.provided.EventProvider;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Service
public class SearchService {

    // Wyszukiwanie działa dopiero od tylu znaków:
    public static final int MIN_QUERY_LENGTH = 3;
    private static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");
    private final EventProvider eventProvider;

    public SearchService(EventProvider eventProvider) {
        this.eventProvider = eventProvider;
    }


    public List<EventInfo> search(SearchRequestDTO request) {
        String query = normalize(request.query());
        CatalogFilter filter = request.filter() == null ? CatalogFilter.none() : request.filter();

        List<EventInfo> events = eventProvider.getEvents(toEventFilter(filter, query));

        if (query == null) {
            return events;
        }
        return events.stream()
                .filter(event -> matches(event.name(), query))
                .toList();
    }

    public boolean matches(String name, String query) {
        String normalizedQuery = normalize(query);
        if (normalizedQuery == null || normalizedQuery.length() < MIN_QUERY_LENGTH) {
            return true;
        }
        return normalize(name) != null && normalize(name).contains(normalizedQuery);
    }

    public String normalize(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim().toLowerCase();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private EventFilter toEventFilter(CatalogFilter filter, String query) {
        return new EventFilter(
                query,
                startOfDay(filter.dateFrom()),
                endOfDay(filter.dateTo()),
                filter.categoryId(),
                filter.organizerId(),
                filter.placeId(),
                null
        );
    }

    private java.time.Instant startOfDay(LocalDate date) {
        if (date == null) {
            return null;
        }
        return date.atStartOfDay(ZONE).toInstant();
    }

    private java.time.Instant endOfDay(LocalDate date) {
        if (date == null) {
            return null;
        }
        // Cały dzień dateTo włącznie, więc bierzemy początek następnego dnia
        return date.plusDays(1).atStartOfDay(ZONE).toInstant();
    }
}
