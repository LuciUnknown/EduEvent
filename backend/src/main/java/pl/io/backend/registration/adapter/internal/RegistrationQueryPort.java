package pl.io.backend.registration.adapter.internal;

import pl.io.backend.registration.dto.EventOccupancyStats;
import pl.io.backend.registration.dto.ParticipantRegistrationDto;
import pl.io.backend.registration.dto.RegistrationHistoryFilter;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface RegistrationQueryPort {
    List<UUID> getMainListUserIds(UUID eventId);

    boolean isUserOnMainList(UUID eventId, UUID userId);

    List<ParticipantRegistrationDto> getUserActiveRegistrations(UUID userId);

    List<ParticipantRegistrationDto> getRegistrationHistory(RegistrationHistoryFilter filter);

    List<ParticipantRegistrationDto> getUserRegistrationHistory(UUID userId);

    List<ParticipantRegistrationDto> getEventRegistrationHistory(UUID eventId);

    List<ParticipantRegistrationDto> getRegistrationHistoryByDateRange(Instant from, Instant to);

    EventOccupancyStats getOccupancyStats(UUID eventId);
}
