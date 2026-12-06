package pl.io.backend.registration.adapter.internal;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import pl.io.backend.registration.adapter.external.EventPort;
import pl.io.backend.registration.domain.Registration;
import pl.io.backend.registration.domain.RegistrationStatus;
import pl.io.backend.registration.dto.ParticipantRegistrationDto;
import pl.io.backend.registration.dto.RegistrationHistoryFilter;
import pl.io.backend.registration.repository.RegistrationRepository;
import pl.io.backend.registration.repository.RegistrationSpecifications;
import pl.io.backend.registration.service.RegistrationManager;
import pl.io.backend.registration.service.WaitingListManager;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RegistrationQueryAdapterTest {

    @Mock
    private RegistrationRepository registrationRepository;

    @Mock
    private WaitingListManager waitingListManager;

    @Mock
    private RegistrationManager registrationManager;

    @Mock
    private EventPort eventPort;

    @InjectMocks
    private RegistrationQueryAdapter adapter;

    private UUID userId;
    private UUID eventId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        eventId = UUID.randomUUID();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnAllStatusesIncludingCancelledInRegistrationHistory() {
        Registration mainList = new Registration(userId, eventId, RegistrationStatus.MAIN_LIST);
        Registration waitingList = new Registration(userId, UUID.randomUUID(), RegistrationStatus.WAITING_LIST);
        Registration cancelled = new Registration(userId, UUID.randomUUID(), RegistrationStatus.CANCELLED);

        when(registrationRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(mainList, waitingList, cancelled));

        RegistrationHistoryFilter filter = new RegistrationHistoryFilter(
                userId,
                null,
                Instant.parse("2026-01-01T00:00:00Z"),
                Instant.parse("2026-12-31T23:59:59Z")
        );

        List<ParticipantRegistrationDto> result = adapter.getRegistrationHistory(filter);

        assertEquals(3, result.size());
        assertEquals(RegistrationStatus.MAIN_LIST, result.get(0).status());
        assertEquals(RegistrationStatus.WAITING_LIST, result.get(1).status());
        assertEquals(RegistrationStatus.CANCELLED, result.get(2).status());
        assertEquals(mainList.getUserId(), result.get(0).userId());
        assertEquals(mainList.getEventId(), result.get(0).eventId());
        assertEquals(mainList.getCreatedAt(), result.get(0).createdAt());

        ArgumentCaptor<Sort> sortCaptor = ArgumentCaptor.forClass(Sort.class);
        verify(registrationRepository).findAll(any(Specification.class), sortCaptor.capture());
        Sort expectedSort = Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));
        assertEquals(expectedSort, sortCaptor.getValue());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldHandleNullFilterInGetRegistrationHistory() {
        when(registrationRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of());

        List<ParticipantRegistrationDto> result = adapter.getRegistrationHistory(null);

        assertTrue(result.isEmpty());
        verify(registrationRepository).findAll(any(Specification.class), any(Sort.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnUserRegistrationHistory() {
        Registration cancelled = new Registration(userId, eventId, RegistrationStatus.CANCELLED);
        when(registrationRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(cancelled));

        List<ParticipantRegistrationDto> result = adapter.getUserRegistrationHistory(userId);

        assertEquals(1, result.size());
        assertEquals(RegistrationStatus.CANCELLED, result.getFirst().status());
        assertEquals(userId, result.getFirst().userId());
    }

    @Test
    void shouldRejectNullUserIdInGetUserRegistrationHistory() {
        assertThrows(NullPointerException.class, () -> adapter.getUserRegistrationHistory(null));
        verifyNoInteractions(registrationRepository);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnEventRegistrationHistory() {
        Registration reg = new Registration(userId, eventId, RegistrationStatus.MAIN_LIST);
        when(registrationRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(reg));

        List<ParticipantRegistrationDto> result = adapter.getEventRegistrationHistory(eventId);

        assertEquals(1, result.size());
        assertEquals(eventId, result.getFirst().eventId());
    }

    @Test
    void shouldRejectNullEventIdInGetEventRegistrationHistory() {
        assertThrows(NullPointerException.class, () -> adapter.getEventRegistrationHistory(null));
        verifyNoInteractions(registrationRepository);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnRegistrationHistoryByDateRange() {
        Instant from = Instant.parse("2026-01-01T00:00:00Z");
        Instant to = Instant.parse("2026-06-01T00:00:00Z");
        Registration reg = new Registration(userId, eventId, RegistrationStatus.MAIN_LIST);
        when(registrationRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(reg));

        List<ParticipantRegistrationDto> result = adapter.getRegistrationHistoryByDateRange(from, to);

        assertEquals(1, result.size());
        verify(registrationRepository).findAll(any(Specification.class), any(Sort.class));
    }

    @Test
    void shouldRejectInvertedDateRangeInFilter() {
        Instant from = Instant.parse("2026-06-01T00:00:00Z");
        Instant to = Instant.parse("2026-01-01T00:00:00Z");

        assertThrows(IllegalArgumentException.class, () -> new RegistrationHistoryFilter(null, null, from, to));
        assertThrows(IllegalArgumentException.class, () -> adapter.getRegistrationHistoryByDateRange(from, to));
    }

    @Test
    void shouldAllowEqualFromAndToInFilter() {
        Instant timestamp = Instant.parse("2026-06-01T12:00:00Z");
        RegistrationHistoryFilter filter = RegistrationHistoryFilter.byDateRange(timestamp, timestamp);

        assertEquals(timestamp, filter.from());
        assertEquals(timestamp, filter.to());
    }

    @Test
    void shouldStillExcludeCancelledInGetUserActiveRegistrations() {
        Registration active = new Registration(userId, eventId, RegistrationStatus.MAIN_LIST);
        Registration cancelled = new Registration(userId, UUID.randomUUID(), RegistrationStatus.CANCELLED);
        when(registrationRepository.findAllByUserId(userId)).thenReturn(List.of(active, cancelled));

        List<ParticipantRegistrationDto> result = adapter.getUserActiveRegistrations(userId);

        assertEquals(1, result.size());
        assertEquals(RegistrationStatus.MAIN_LIST, result.getFirst().status());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void shouldBuildPredicatesForAllProvidedFilterFields() {
        Root<Registration> root = mock(Root.class);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        CriteriaBuilder cb = mock(CriteriaBuilder.class);

        Path userIdPath = mock(Path.class);
        Path eventIdPath = mock(Path.class);
        Path createdAtPath = mock(Path.class);
        Predicate p1 = mock(Predicate.class);
        Predicate p2 = mock(Predicate.class);
        Predicate p3 = mock(Predicate.class);
        Predicate p4 = mock(Predicate.class);
        Predicate combined = mock(Predicate.class);

        Instant from = Instant.parse("2026-01-01T00:00:00Z");
        Instant to = Instant.parse("2026-12-31T23:59:59Z");

        when(root.get("userId")).thenReturn(userIdPath);
        when(root.get("eventId")).thenReturn(eventIdPath);
        when(root.get("createdAt")).thenReturn(createdAtPath);
        when(cb.equal(userIdPath, userId)).thenReturn(p1);
        when(cb.equal(eventIdPath, eventId)).thenReturn(p2);
        when(cb.greaterThanOrEqualTo(createdAtPath, from)).thenReturn(p3);
        when(cb.lessThanOrEqualTo(createdAtPath, to)).thenReturn(p4);
        when(cb.and(any(Predicate.class), any(Predicate.class))).thenReturn(combined);

        RegistrationHistoryFilter filter = new RegistrationHistoryFilter(userId, eventId, from, to);
        Specification<Registration> spec = RegistrationSpecifications.matching(filter);

        Predicate result = spec.toPredicate(root, query, cb);

        assertNotNull(result);
        verify(cb).equal(userIdPath, userId);
        verify(cb).equal(eventIdPath, eventId);
        verify(cb).greaterThanOrEqualTo(createdAtPath, from);
        verify(cb).lessThanOrEqualTo(createdAtPath, to);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldBuildUnrestrictedPredicateWhenFilterIsEmpty() {
        Root<Registration> root = mock(Root.class);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        CriteriaBuilder cb = mock(CriteriaBuilder.class);

        Specification<Registration> spec = RegistrationSpecifications.matching(RegistrationHistoryFilter.none());
        Predicate result = spec.toPredicate(root, query, cb);

        assertNull(result);
        verifyNoInteractions(root, cb);
    }
}
