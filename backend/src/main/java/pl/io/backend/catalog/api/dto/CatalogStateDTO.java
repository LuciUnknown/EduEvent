package pl.io.backend.catalog.api.dto;

import java.util.List;

// GET /api/catalog/filters, żeby frontend mógł pobrać nazwy filtrów/pól sortowania
public record CatalogStateDTO(
        int minQueryLength,
        List<String> filters,
        List<String> sortFields,
        List<String> viewModes
) {
}
