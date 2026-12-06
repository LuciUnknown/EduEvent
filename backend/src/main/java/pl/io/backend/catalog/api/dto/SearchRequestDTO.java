package pl.io.backend.catalog.api.dto;

public record SearchRequestDTO(
        String query,
        CatalogFilter filter,
        SortCriteria sort
) {

    public static SearchRequestDTO empty() {
        return new SearchRequestDTO(null, CatalogFilter.none(), SortCriteria.none());
    }
}
