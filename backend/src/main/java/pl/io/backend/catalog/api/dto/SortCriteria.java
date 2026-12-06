package pl.io.backend.catalog.api.dto;

import pl.io.backend.catalog.enums.SortField;

public record SortCriteria(
        SortField field,
        boolean ascending
) {

    public SortCriteria(SortField field) {
        this(field, true);
    }

    public static SortCriteria none() {
        return new SortCriteria(null, true);
    }
}
