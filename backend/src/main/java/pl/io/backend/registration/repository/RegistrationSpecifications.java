package pl.io.backend.registration.repository;

import org.springframework.data.jpa.domain.Specification;
import pl.io.backend.registration.domain.Registration;
import pl.io.backend.registration.dto.RegistrationHistoryFilter;

import java.util.ArrayList;
import java.util.List;

public final class RegistrationSpecifications {

    private RegistrationSpecifications() {
    }

    public static Specification<Registration> matching(RegistrationHistoryFilter filter) {
        RegistrationHistoryFilter effective = filter == null ? RegistrationHistoryFilter.none() : filter;
        List<Specification<Registration>> conditions = new ArrayList<>();

        if (effective.userId() != null) {
            conditions.add((root, query, cb) -> cb.equal(root.get("userId"), effective.userId()));
        }
        if (effective.eventId() != null) {
            conditions.add((root, query, cb) -> cb.equal(root.get("eventId"), effective.eventId()));
        }
        if (effective.from() != null) {
            conditions.add((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), effective.from()));
        }
        if (effective.to() != null) {
            conditions.add((root, query, cb) -> cb.lessThanOrEqualTo(root.get("createdAt"), effective.to()));
        }

        return Specification.allOf(conditions);
    }
}
