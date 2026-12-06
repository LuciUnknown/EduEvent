package pl.io.backend.catalog.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.io.backend.catalog.api.dto.CatalogFilter;
import pl.io.backend.catalog.api.dto.CatalogStateDTO;
import pl.io.backend.catalog.api.dto.EventCardDTO;
import pl.io.backend.catalog.api.dto.SortCriteria;
import pl.io.backend.catalog.enums.AvailabilityStatus;
import pl.io.backend.catalog.enums.SortField;
import pl.io.backend.catalog.enums.ViewMode;
import pl.io.backend.catalog.service.CatalogService;
import pl.io.backend.catalog.service.SearchService;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/catalog")
public class CatalogController {

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/events")
    public List<EventCardDTO> events(@RequestParam(required = false) String query,
                                     @RequestParam(required = false) LocalDate dateFrom,
                                     @RequestParam(required = false) LocalDate dateTo,
                                     @RequestParam(required = false) UUID categoryId,
                                     @RequestParam(required = false) UUID organizerId,
                                     @RequestParam(required = false) UUID placeId,
                                     @RequestParam(required = false) SortField sort,
                                     @RequestParam(defaultValue = "true") boolean ascending) {
        CatalogFilter filter = new CatalogFilter(dateFrom, dateTo, categoryId, organizerId, placeId);
        SortCriteria sortCriteria = sort == null ? SortCriteria.none() : new SortCriteria(sort, ascending);
        return catalogService.getEvents(query, filter, sortCriteria);
    }

    @GetMapping("/filters")
    public CatalogStateDTO filters() {
        return new CatalogStateDTO(
                SearchService.MIN_QUERY_LENGTH,
                List.of("dateFrom", "dateTo", "categoryId", "organizerId", "placeId"),
                Arrays.stream(SortField.values()).map(Enum::name).toList(),
                Arrays.stream(ViewMode.values()).map(Enum::name).toList()
        );
    }


    @GetMapping("/availability-statuses")
    public List<String> availabilityStatuses() {
        return Arrays.stream(AvailabilityStatus.values()).map(Enum::name).toList();
    }
}
