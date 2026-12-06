package pl.io.backend.registration.adapter.internal;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.io.backend.registration.adapter.external.EventPort;
import pl.io.backend.registration.domain.Registration;
import pl.io.backend.registration.domain.RegistrationStatus;
import pl.io.backend.registration.dto.EventOccupancyStats;
import pl.io.backend.registration.dto.ParticipantRegistrationDto;
import pl.io.backend.registration.dto.RegistrationHistoryFilter;
import pl.io.backend.registration.repository.RegistrationRepository;
import pl.io.backend.registration.repository.RegistrationSpecifications;
import pl.io.backend.registration.service.RegistrationManager;
import pl.io.backend.registration.service.WaitingListManager;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Component
@Transactional(readOnly = true)
public class RegistrationQueryAdapter implements RegistrationQueryPort {
    private static final Sort HISTORY_SORT = Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));

    private final RegistrationRepository registrationRepository;
    private final WaitingListManager waitingListManager;
    private final RegistrationManager registrationManager;
    private final EventPort eventPort;

    public RegistrationQueryAdapter(RegistrationRepository registrationRepository, WaitingListManager waitingListManager, RegistrationManager registrationManager, EventPort eventPort) {
        this.registrationRepository = registrationRepository;
        this.waitingListManager = waitingListManager;
        this.registrationManager = registrationManager;
        this.eventPort = eventPort;
    }

    @Override
    public List<UUID> getMainListUserIds(UUID eventId) {
        return registrationRepository.findAllByEventIdAndStatus(eventId, RegistrationStatus.MAIN_LIST)
                .stream()
                .map(Registration::getUserId)
                .toList();
    }

    @Override
    public boolean isUserOnMainList(UUID eventId, UUID userId) {
        return registrationRepository.findActiveByEventAndUser(eventId, userId)
                .map(reg -> reg.getStatus() == RegistrationStatus.MAIN_LIST)
                .orElse(false);
    }

    @Override
    public List<ParticipantRegistrationDto> getUserActiveRegistrations(UUID userId) {
        return registrationRepository.findAllByUserId(userId).stream()
                .filter(reg -> reg.getStatus() != RegistrationStatus.CANCELLED)
                .map(this::toParticipantRegistrationDto)
                .toList();
    }

    @Override
    public List<ParticipantRegistrationDto> getRegistrationHistory(RegistrationHistoryFilter filter) {
        RegistrationHistoryFilter effectiveFilter = filter == null ? RegistrationHistoryFilter.none() : filter;
        return registrationRepository.findAll(RegistrationSpecifications.matching(effectiveFilter), HISTORY_SORT)
                .stream()
                .map(this::toParticipantRegistrationDto)
                .toList();
    }

    @Override
    public List<ParticipantRegistrationDto> getUserRegistrationHistory(UUID userId) {
        Objects.requireNonNull(userId, "userId must not be null");
        return getRegistrationHistory(RegistrationHistoryFilter.byUserId(userId));
    }

    @Override
    public List<ParticipantRegistrationDto> getEventRegistrationHistory(UUID eventId) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        return getRegistrationHistory(RegistrationHistoryFilter.byEventId(eventId));
    }

    @Override
    public List<ParticipantRegistrationDto> getRegistrationHistoryByDateRange(Instant from, Instant to) {
        return getRegistrationHistory(RegistrationHistoryFilter.byDateRange(from, to));
    }

    @Override
    public EventOccupancyStats getOccupancyStats(UUID eventId) {
        int limit = eventPort.getParticipantLimit(eventId);
        int mainListCount = registrationManager.getMainListCount(eventId);
        int availableSlots = registrationManager.getAvailableSlotsCount(eventId);
        int waitingListLength = waitingListManager.getQueueLength(eventId);

        return new EventOccupancyStats(eventId, limit, mainListCount, availableSlots, waitingListLength);
    }

    private ParticipantRegistrationDto toParticipantRegistrationDto(Registration registration) {
        return new ParticipantRegistrationDto(
                registration.getUserId(),
                registration.getEventId(),
                registration.getStatus(),
                registration.getCreatedAt()
        );
    }
}
