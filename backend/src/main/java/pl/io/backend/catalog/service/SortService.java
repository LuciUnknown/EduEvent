package pl.io.backend.catalog.service;

import org.springframework.stereotype.Service;
import pl.io.backend.catalog.api.dto.EventCardDTO;
import pl.io.backend.catalog.api.dto.SortCriteria;
import pl.io.backend.catalog.enums.AvailabilityStatus;
import pl.io.backend.catalog.enums.SortField;

import java.util.Comparator;
import java.util.List;

@Service
public class SortService {

    public List<EventCardDTO> sort(List<EventCardDTO> items, SortCriteria criteria) {
        if (criteria == null || criteria.field() == null) {
            return items;
        }
        Comparator<EventCardDTO> comparator = comparatorFor(criteria.field());
        if (!criteria.ascending()) {
            comparator = comparator.reversed();
        }
        return items.stream().sorted(comparator).toList();
    }

    public Comparator<EventCardDTO> comparatorFor(SortField field) {
        return switch (field) {
            case DATE -> Comparator.comparing(EventCardDTO::startDate);
            case ALPHABETICAL -> Comparator.comparing(EventCardDTO::name, String.CASE_INSENSITIVE_ORDER);
            case AVAILABILITY -> Comparator
                    .comparingInt(SortService::freePlaces)
                    .reversed()
                    .thenComparing(EventCardDTO::startDate);
        };
    }

    private static int freePlaces(EventCardDTO card) {
        if (card.availability() == null) {
            return -1;
        }
        if (card.availability().status() == AvailabilityStatus.FULL) {
            return 0;
        }
        return card.availability().free();
    }
}
