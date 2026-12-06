package pl.io.backend.catalog.api.dto;

import java.time.LocalDate;
import java.util.UUID;

//Filtry katalogu, każde pole może być null - wtedy nie zawęża wyników
public record CatalogFilter(
        LocalDate dateFrom,
        LocalDate dateTo,
        UUID categoryId,
        UUID organizerId,
        UUID placeId
) {

    // Filtr bez żadnych warunków
    public static CatalogFilter none() {
        return new CatalogFilter(null, null, null, null, null);
    }
}
