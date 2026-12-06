package pl.io.backend.registration.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.io.backend.registration.adapter.external.CalendarPort;
import pl.io.backend.registration.adapter.external.EventPort;
import pl.io.backend.registration.adapter.external.NotificationPort;
import pl.io.backend.registration.adapter.external.UserPort;
import pl.io.backend.registration.domain.Registration;
import pl.io.backend.registration.domain.RegistrationStatus;
import pl.io.backend.registration.dto.RegistrationResponse;
import pl.io.backend.registration.exception.AlreadyRegisteredException;
import pl.io.backend.registration.exception.EventNotAvailableException;
import pl.io.backend.registration.exception.InvalidParticipantLimitException;
import pl.io.backend.registration.exception.RegistrationAccessDeniedException;
import pl.io.backend.registration.exception.RegistrationNotFoundException;
import pl.io.backend.registration.exception.UnauthenticatedException;
import pl.io.backend.registration.exception.UserNotFoundException;
import pl.io.backend.registration.repository.RegistrationRepository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

@Service
@Transactional(readOnly = true)
public class RegistrationManager {
    private final RegistrationRepository registrationRepository;
    private final WaitingListManager waitingListManager;
    private final EventPort eventPort;
    private final CalendarPort calendarPort;
    private final NotificationPort notificationPort;
    private final UserPort userPort;
    private final RegistrationPdfExporter registrationPdfExporter;
    private final RegistrationCsvExporter registrationCsvExporter;

    private final Logger log = LoggerFactory.getLogger(RegistrationManager.class);

    public RegistrationManager(
            RegistrationRepository registrationRepository,
            WaitingListManager waitingListManager,
            EventPort eventPort,
            CalendarPort calendarPort,
            NotificationPort notificationPort,
            UserPort userPort,
            RegistrationPdfExporter registrationPdfExporter,
            RegistrationCsvExporter registrationCsvExporter
    ) {
        this.registrationRepository = registrationRepository;
        this.waitingListManager = waitingListManager;
        this.eventPort = eventPort;
        this.calendarPort = calendarPort;
        this.notificationPort = notificationPort;
        this.userPort = userPort;
        this.registrationPdfExporter = registrationPdfExporter;
        this.registrationCsvExporter = registrationCsvExporter;
    }

    private RegistrationResponse mapToResponse(Registration reg) {
        Integer queuePos = null;
        if (reg.getStatus() == RegistrationStatus.WAITING_LIST) {
            queuePos = waitingListManager.getQueuePosition(reg);
        }

        return new RegistrationResponse(
                reg.getId(),
                reg.getUserId(),
                reg.getEventId(),
                reg.getStatus(),
                reg.getCreatedAt(),
                queuePos
        );
    }

    @Transactional
    public RegistrationResponse registerParticipant(UUID userId, UUID eventId) {
        if (userId == null || !userPort.exists(userId)) {
            throw new UserNotFoundException(userId);
        }
        if (!eventPort.isRegistrationOpen(eventId)) {
            throw new EventNotAvailableException(eventId);
        }

        registrationRepository.findActiveByEventAndUser(eventId, userId)
                .ifPresent(existing -> {
                    if (existing.getStatus() != RegistrationStatus.CANCELLED) {
                        throw new AlreadyRegisteredException(userId, eventId);
                    }
                });

        Registration saved;
        if (getAvailableSlotsCount(eventId) > 0) {
//            MAIN_LIST
            saved = registrationRepository.save(new Registration(userId, eventId, RegistrationStatus.MAIN_LIST));
            calendarPort.addScheduleEntry(userId, eventId);
        } else {
//            WAITING_LIST
            saved = waitingListManager.addToWaitingList(userId, eventId);
        }

        var response = mapToResponse(saved);

        if (saved.getStatus() == RegistrationStatus.MAIN_LIST) {
            sendNotificationSafely(() -> notificationPort.sendMainListConfirmation(userId, eventId), "main list confirmation");
        } else {
            sendNotificationSafely(() -> notificationPort.sendWaitingListConfirmation(userId, eventId, response.queuePosition()), "waiting list confirmation");
        }

        return response;
    }

    public List<RegistrationResponse> getParticipantRegistrations(UUID userId) {
        return registrationRepository.findAllByUserId(userId).stream()
                .filter(res -> res.getStatus() != RegistrationStatus.CANCELLED)
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional
    public boolean cancelRegistration(UUID userId, UUID eventId) {
        var registration = registrationRepository.findActiveByEventAndUser(eventId, userId).orElseThrow(() -> new RegistrationNotFoundException("No active registration found for user %s and event %s".formatted(userId, eventId)));
        var prevStatus = registration.getStatus();

        registration.cancel();
        registrationRepository.save(registration);

        if (prevStatus == RegistrationStatus.MAIN_LIST) {
            calendarPort.removeScheduleEntry(userId, eventId);

            waitingListManager.popNextInQueue(eventId).ifPresent(promoted -> {
                calendarPort.addScheduleEntry(promoted.getUserId(), eventId);
                sendNotificationSafely(() -> notificationPort.sendPromotionNotification(promoted.getUserId(), eventId), "waiting list promotion");
            });
        }

        return true;
    }

    public int getMainListCount(UUID eventId) {
        return (int) registrationRepository.countByEventIdAndStatus(eventId, RegistrationStatus.MAIN_LIST);
    }

    public int getAvailableSlotsCount(UUID eventId) {
        int limit = eventPort.getParticipantLimit(eventId);
        return Math.max(0, limit - getMainListCount(eventId));
    }


    public List<RegistrationResponse> getMainList(UUID eventId) {
        return this.registrationRepository.findByEventIdAndStatusOrderByCreatedAtAscIdAsc(eventId, RegistrationStatus.MAIN_LIST).stream().map(this::mapToResponse).toList();
    }

    public List<RegistrationResponse> getWaitingList(UUID eventId) {
        return this.registrationRepository.findWaitingByEventOrderByCreatedAtAsc(eventId).stream().map(this::mapToResponse).toList();
    }

    public byte[] exportListToPdf(UUID actorId, UUID eventId) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        verifyOrganizerOrAdminAccess(actorId, eventId);
        int participantLimit = eventPort.getParticipantLimit(eventId);
        List<RegistrationResponse> mainList = getMainList(eventId);
        List<RegistrationResponse> waitingList = getWaitingList(eventId);
        Map<UUID, String> displayNames = resolveUserDisplayNames(mainList, waitingList);
        return registrationPdfExporter.export(eventId, participantLimit, mainList, waitingList, displayNames);
    }

    public byte[] exportListToCsv(UUID actorId, UUID eventId) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        verifyOrganizerOrAdminAccess(actorId, eventId);
        List<RegistrationResponse> mainList = getMainList(eventId);
        List<RegistrationResponse> waitingList = getWaitingList(eventId);
        Map<UUID, String> displayNames = resolveUserDisplayNames(mainList, waitingList);
        return registrationCsvExporter.export(eventId, mainList, waitingList, displayNames);
    }

    @Transactional
    public int onParticipantLimitIncreased(UUID actorId, UUID eventId, int newLimit) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        verifyOrganizerOrAdminAccess(actorId, eventId);
        return onParticipantLimitIncreased(eventId, newLimit);
    }

    @Transactional
    public int onParticipantLimitIncreased(UUID eventId, int newLimit) {
        if (newLimit < 0) {
            throw new InvalidParticipantLimitException(newLimit);
        }

        int currentMainListCount = getMainListCount(eventId);
        int slotsToFill = Math.max(0, newLimit - currentMainListCount);
        int promotedCount = 0;

        for (int i = 0; i < slotsToFill; i++) {
            var nextOpt = waitingListManager.popNextInQueue(eventId);
            if (nextOpt.isEmpty()) {
                break;
            }

            Registration promoted = nextOpt.get();
            calendarPort.addScheduleEntry(promoted.getUserId(), eventId);
            sendNotificationSafely(
                    () -> notificationPort.sendPromotionNotification(promoted.getUserId(), eventId),
                    "limit increase promotion"
            );
            promotedCount++;
        }

        return promotedCount;
    }

    private void verifyOrganizerOrAdminAccess(UUID actorId, UUID eventId) {
        if (actorId == null) {
            throw new UnauthenticatedException("Authentication required");
        }
        UserPort.UserSummary actor = userPort.findUser(actorId)
                .orElseThrow(() -> new UnauthenticatedException("Authenticated user not found"));

        if (actor.isAdmin()) {
            return;
        }
        if (!actor.isOrganizer()) {
            throw new RegistrationAccessDeniedException("Only an organizer or administrator can perform this action");
        }

        Optional<UUID> ownerId = eventPort.getEventOwnerId(eventId);
        if (ownerId.isPresent() && !ownerId.get().equals(actor.id())) {
            throw new RegistrationAccessDeniedException("Organizer does not own event " + eventId);
        }
    }

    private Map<UUID, String> resolveUserDisplayNames(
            List<RegistrationResponse> mainList,
            List<RegistrationResponse> waitingList
    ) {
        Map<UUID, String> displayNames = new HashMap<>();
        Stream.concat(mainList.stream(), waitingList.stream())
                .map(RegistrationResponse::userId)
                .filter(Objects::nonNull)
                .distinct()
                .forEach(uid -> userPort.findUser(uid)
                        .map(UserPort.UserSummary::displayName)
                        .ifPresent(name -> displayNames.put(uid, name)));
        return displayNames;
    }

    private void sendNotificationSafely(Runnable action, String context) {
        try {
            action.run();
        } catch (Exception ex) {
            log.warn("Failed to send notification ({}), continuing without rollback", context, ex);
        }
    }
}
