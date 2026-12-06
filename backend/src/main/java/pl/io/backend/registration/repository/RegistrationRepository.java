package pl.io.backend.registration.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import pl.io.backend.registration.domain.Registration;
import pl.io.backend.registration.domain.RegistrationStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RegistrationRepository extends JpaRepository<Registration, UUID>, JpaSpecificationExecutor<Registration> {
    // Used for registration duplication checking
    @Query("SELECT r FROM Registration AS r WHERE r.eventId = :eventId AND r.userId = :userId AND r.status <> RegistrationStatus.CANCELLED")
    Optional<Registration> findActiveByEventAndUser(@Param("eventId") UUID eventId, @Param("userId") UUID userId);

    // Get all reservations for a "my reservations" page
    List<Registration> findAllByUserId(UUID userId);

    // Calculating confirmed reservations (limit check in EventRegistrationContext)
    long countByEventIdAndStatus(UUID eventId, RegistrationStatus status);

    // Get first in line in waiting list
    Optional<Registration> findFirstByEventIdAndStatusOrderByCreatedAtAsc(UUID eventId, RegistrationStatus status);
    // Tie-breaker version
    Optional<Registration> findFirstByEventIdAndStatusOrderByCreatedAtAscIdAsc(UUID eventId, RegistrationStatus status);

    // Calculating position in waiting list queue (how many are waiting in line in front of this user)
    long countByEventIdAndStatusAndCreatedAtBefore(UUID eventId, RegistrationStatus status, Instant createdAt);

    // Deterministic queue position calculation with id tie-breaker when timestamps are equal
    @Query("""
            SELECT COUNT(r) FROM Registration r
            WHERE r.eventId = :eventId
              AND r.status = :status
              AND (r.createdAt < :createdAt OR (r.createdAt = :createdAt AND r.id < :id))
            """)
    long countPrecedingInQueue(
            @Param("eventId") UUID eventId,
            @Param("status") RegistrationStatus status,
            @Param("createdAt") Instant createdAt,
            @Param("id") UUID id
    );

    // Used for getting the users from the waiting list
    List<Registration> findByEventIdAndStatusOrderByCreatedAtAsc(UUID eventId, RegistrationStatus status);

    // Deterministic FIFO ordering with id tie-breaker when timestamps are equal
    List<Registration> findByEventIdAndStatusOrderByCreatedAtAscIdAsc(UUID eventId, RegistrationStatus status);

    // Convenience FIFO query for the waiting list
    default List<Registration> findWaitingByEventOrderByCreatedAtAsc(UUID eventId) {
        return findByEventIdAndStatusOrderByCreatedAtAscIdAsc(eventId, RegistrationStatus.WAITING_LIST);
    }

    // Get all confirmed participants (for Module 6)
    List<Registration> findAllByEventIdAndStatus(UUID eventId, RegistrationStatus status);
}
