package pl.io.backend.event.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.io.backend.event.domain.*;
import pl.io.backend.event.domain.enums.EventStatus;
import pl.io.backend.event.integration.required.EventNotificationType;
import pl.io.backend.event.integration.required.NotificationSender;
import pl.io.backend.event.integration.required.UserProvider;
import pl.io.backend.event.repository.EventRepository;
import pl.io.backend.event.repository.PlaceRepository;
import pl.io.backend.event.service.exception.EventAccessDeniedException;
import pl.io.backend.event.service.exception.EventNotFoundException;
import pl.io.backend.event.service.exception.EventStateException;
import pl.io.backend.event.service.exception.EventValidationException;
import pl.io.backend.event.domain.enums.AttachmentType;
import pl.io.backend.event.repository.EventAttachmentDataRepository;

import java.time.Instant;
import java.util.*;

import static pl.io.backend.event.domain.enums.EventStatus.*;

@Service
@Transactional
public class EventService {
    private static final Map<EventStatus, Set<EventStatus>> ALLOWED_STATUS_CHANGES = Map.of(
            DRAFT, Set.of(PUBLISHED),
            PUBLISHED, Set.of(REGISTRATION_OPEN, REGISTRATION_CLOSED),
            REGISTRATION_OPEN, Set.of(REGISTRATION_CLOSED),
            REGISTRATION_CLOSED, Set.of(REGISTRATION_OPEN),
            ENDED, Set.of(ARCHIVED),
            CANCELLED, Set.of(ARCHIVED)
    );
    private final EventRepository eventRepository;
    private final PlaceRepository placeRepository;
    private final UserProvider userProvider;
    private final NotificationSender notificationSender;
    private final EventAttachmentDataRepository attachmentDataRepository;

    public EventService(EventRepository eventRepository,
                        PlaceRepository placeRepository,
                        UserProvider userProvider,
                        NotificationSender notificationSender, EventAttachmentDataRepository attachmentDataRepository) {
        this.eventRepository = eventRepository;
        this.placeRepository = placeRepository;
        this.userProvider = userProvider;
        this.notificationSender = notificationSender;
        this.attachmentDataRepository = attachmentDataRepository;
    }

    private Event findManageableEvent(UUID userId, UUID eventId) {
        if (!isOrganizerOrAdmin(userId)) {
            throw new EventAccessDeniedException("Brak dostępu");
        }
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new EventNotFoundException("Nie ma wydarzenia o id " + eventId));

        boolean isAdmin = userProvider.hasRole(userId, UserProvider.ADMIN);
        if (!isAdmin && !Objects.equals(event.getOwnerId(), userId)) {
            throw new EventAccessDeniedException("To nie jest Twoje wydarzenie");
        }
        return event;
    }

    private boolean isOrganizerOrAdmin(UUID userId) {
        return userProvider.hasRole(userId, UserProvider.ORGANIZER)
                || userProvider.hasRole(userId, UserProvider.ADMIN);
    }

    private void validate(EventData data, boolean alreadyStarted) {
        if (data.name() == null || data.name().isBlank()) {
            throw new EventValidationException("Nazwa wydarzenia jest wymagana");
        }
        if (data.limit() <= 0) {
            throw new EventValidationException("Limit miejsc musi być większy od zera");
        }
        validateDates(data.startDate(), data.endDate(), alreadyStarted);
    }

    private void validateDates(Instant start, Instant end, boolean startMayBeInPast) {
        if (start == null || end == null) {
            throw new EventValidationException("Data rozpoczęcia i zakończenia są wymagane");
        }
        Instant now = Instant.now();
        if (!startMayBeInPast && start.isBefore(now)) {
            throw new EventValidationException("Data rozpoczęcia nie może być w przeszłości");
        }
        if (end.isBefore(now)) {
            throw new EventValidationException("Data zakończenia nie może być w przeszłości");
        }
        if (!end.isAfter(start)) {
            throw new EventValidationException("Data zakończenia musi być późniejsza niż data rozpoczęcia");
        }
    }

    private void applyData(Event event, EventData data) {
        event.setName(data.name());
        event.setDescription(data.description());
        event.setAgenda(data.agenda());
        event.setSeatLimit(data.limit());
        event.setStartDate(data.startDate());
        event.setEndDate(data.endDate());
        event.setCategoryIds(data.categoryIds() == null ? Set.of() : data.categoryIds());

        if (data.placeId() == null) {
            event.setPlace(null);
        } else {
            Place place = placeRepository.findById(data.placeId())
                    .orElseThrow(() -> new EventValidationException("Nie ma miejsca o id " + data.placeId()));
            event.setPlace(place);
        }

        event.clearRequirements();
        List<EventData.RequirementData> requirements = data.requirements() == null ? List.of() : data.requirements();
        for (EventData.RequirementData r : requirements) {
            event.addRequirement(new EventRequirement(r.type(), r.value()));
        }
    }

    public Event createEvent(UUID userId, EventData data) {
        return create(userId, data, PUBLISHED);
    }

    public Event saveDraft(UUID userId, EventData data) {
        return create(userId, data, DRAFT);
    }

    private Event create(UUID userId, EventData data, EventStatus status) {
        if (!isOrganizerOrAdmin(userId)) {
            throw new EventAccessDeniedException("Tylko organizator lub administrator może tworzyć wydarzenia");
        }
        validate(data, false);

        Event event = new Event(data.name(), data.limit(), data.startDate(), data.endDate(), userId, status);
        applyData(event, data);
        return eventRepository.save(event);
    }

    public Event updateEvent(UUID userId, UUID eventId, EventData data) {
        Event event = findManageableEvent(userId, eventId);

        if (!event.isEditable()) {
            throw new EventStateException("Edycja zablokowana: wydarzenie ma status " + event.getStatus());
        }
        boolean started = event.getStatus() == IN_PROGRESS;
        if (started && !event.getStartDate().equals(data.startDate())) {
            throw new EventStateException("Nie można zmienić daty rozpoczęcia wydarzenia, które już trwa");
        }
        validate(data, started);

        boolean rescheduled = !event.getStartDate().equals(data.startDate())
                || !event.getEndDate().equals(data.endDate());

        applyData(event, data);

        if (rescheduled && event.getStatus() != DRAFT) {
            notificationSender.sendNotification(event.getId(), EventNotificationType.EVENT_RESCHEDULED,
                    "Zmieniono termin wydarzenia \"" + event.getName() + "\"");
        }
        return event;
    }

    public void deleteEvent(UUID userId, UUID eventId) {
        Event event = findManageableEvent(userId, eventId);
        if (!event.isDeletable()) {
            throw new EventStateException("Nie można usunąć wydarzenia, które się zakończyło");
        }
        eventRepository.delete(event);
    }

    @Transactional(readOnly = true)
    public EventData duplicateEvent(UUID userId, UUID eventId) {
        Event original = findManageableEvent(userId, eventId);
        return new EventData(
                original.getName() + " (kopia)",
                original.getDescription(),
                original.getAgenda(),
                original.getSeatLimit(),
                original.getStartDate(),
                original.getEndDate(),
                original.getPlace() == null ? null : original.getPlace().getId(),
                Set.copyOf(original.getCategoryIds()),
                original.getRequirements().stream()
                        .map(r -> new EventData.RequirementData(r.getType(), r.getValue()))
                        .toList()
        );
    }

    public Event publishEvent(UUID userId, UUID eventId) {
        Event event = findManageableEvent(userId, eventId);
        if (event.getStatus() != DRAFT) {
            throw new EventStateException("Opublikować można tylko szkic");
        }
        validateDates(event.getStartDate(), event.getEndDate(), false);
        event.setStatus(PUBLISHED);
        return event;
    }

    public Event changeStatus(UUID userId, UUID eventId, EventStatus newStatus) {
        Event event = findManageableEvent(userId, eventId);
        EventStatus oldStatus = event.getStatus();

        Set<EventStatus> allowed = ALLOWED_STATUS_CHANGES.getOrDefault(oldStatus, Set.of());
        if (!allowed.contains(newStatus)) {
            throw new EventStateException("Niedozwolona zmiana statusu: " + oldStatus + " -> " + newStatus);
        }
        if (oldStatus == DRAFT) {
            validateDates(event.getStartDate(), event.getEndDate(), false);
        }
        event.setStatus(newStatus);

        return event;
    }

    public Event cancelEvent(UUID userId, UUID eventId) {
        Event event = findManageableEvent(userId, eventId);
        Set<EventStatus> cancellable = Set.of(PUBLISHED, REGISTRATION_OPEN, REGISTRATION_CLOSED, IN_PROGRESS);
        if (!cancellable.contains(event.getStatus())) {
            throw new EventStateException("Nie można odwołać wydarzenia o statusie " + event.getStatus());
        }
        event.setStatus(CANCELLED);
        notificationSender.sendNotification(event.getId(), EventNotificationType.EVENT_CANCELLED,
                "Wydarzenie \"" + event.getName() + "\" zostało odwołane");
        return event;
    }

    public Event archiveEvent(UUID userId, UUID eventId) {
        Event event = findManageableEvent(userId, eventId);
        if (event.getStatus() != ENDED && event.getStatus() != CANCELLED) {
            throw new EventStateException("Zarchiwizować można tylko wydarzenie zakończone lub odwołane");
        }
        event.setStatus(ARCHIVED);
        return event;
    }

    private static final long MAX_ATTACHMENT_SIZE = 5 * 1024 * 1024;

    public EventAttachment addAttachment(UUID userId, UUID eventId, AttachmentType type, String description,
                                         String fileName, String contentType, byte[] content) {
        Event event = findManageableEvent(userId, eventId);
        if (!event.isEditable()) {
            throw new EventStateException("Nie można dodawać plików do zakończonego lub odwołanego wydarzenia");
        }
        if (content == null || content.length == 0) {
            throw new EventValidationException("Plik jest pusty");
        }
        if (content.length > MAX_ATTACHMENT_SIZE) {
            throw new EventValidationException("Plik może mieć najwyżej 5 MB");
        }
        if (contentType == null || contentType.isBlank()) {
            contentType = "application/octet-stream";
        }
        if (type == AttachmentType.BANNER && !contentType.startsWith("image/")) {
            throw new EventValidationException("Baner musi być obrazkiem (np. JPG albo PNG)");
        }
        if (type == AttachmentType.BANNER) {
            event.getAttachments().stream()
                    .filter(a -> a.getType() == AttachmentType.BANNER)
                    .toList()
                    .forEach(event::removeAttachment);
        }

        EventAttachment attachment = new EventAttachment(
                fileName == null || fileName.isBlank() ? "plik" : fileName,
                contentType, content.length, description, type);
        event.addAttachment(attachment);
        eventRepository.flush();
        attachmentDataRepository.save(new EventAttachmentData(attachment, content));
        return attachment;
    }

    public void removeAttachment(UUID userId, UUID eventId, UUID attachmentId) {
        Event event = findManageableEvent(userId, eventId);
        EventAttachment attachment = event.getAttachments().stream()
                .filter(a -> a.getId().equals(attachmentId))
                .findFirst()
                .orElseThrow(() -> new EventNotFoundException("Nie ma pliku o id " + attachmentId));
        event.removeAttachment(attachment);
    }
}