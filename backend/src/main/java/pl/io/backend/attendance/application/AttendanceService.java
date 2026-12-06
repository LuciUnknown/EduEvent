package pl.io.backend.attendance.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.io.backend.attendance.api.dto.AttendanceContextDto;
import pl.io.backend.attendance.api.dto.AttendanceDayDto;
import pl.io.backend.attendance.api.dto.AttendanceEntryDto;
import pl.io.backend.attendance.api.dto.AttendanceHistoryDayDto;
import pl.io.backend.attendance.api.dto.AttendanceQuery;
import pl.io.backend.attendance.api.dto.AttendanceTagDto;
import pl.io.backend.attendance.api.dto.ConfirmationAccessPreviewDto;
import pl.io.backend.attendance.api.dto.IssuedConfirmationAccessDto;
import pl.io.backend.attendance.api.dto.PageDto;
import pl.io.backend.attendance.application.port.AttendancePersistence;
import pl.io.backend.attendance.application.port.EventProviderInt;
import pl.io.backend.attendance.application.port.RegistrationProvider;
import pl.io.backend.attendance.application.port.model.Actor;
import pl.io.backend.attendance.application.port.model.Event;
import pl.io.backend.attendance.application.port.model.Participant;
import pl.io.backend.attendance.domain.Attendance;
import pl.io.backend.attendance.domain.AttendanceDay;
import pl.io.backend.attendance.domain.AttendanceMethod;
import pl.io.backend.attendance.domain.AttendanceRecord;
import pl.io.backend.attendance.domain.AttendanceStatus;
import pl.io.backend.attendance.domain.AttendanceTag;
import pl.io.backend.attendance.domain.ConfirmationAccess;

import static pl.io.backend.attendance.application.AttendanceException.Kind.*;

@Service
@Transactional(readOnly = true)
public class AttendanceService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final AttendancePersistence store;
    private final EventProviderInt events;
    private final RegistrationProvider registrations;
    private final AttendancePolicy policy;
    private final Clock clock;

    public AttendanceService(AttendancePersistence store, EventProviderInt events, RegistrationProvider registrations,
                             AttendancePolicy policy, Clock clock) {
        this.store = store;
        this.events = events;
        this.registrations = registrations;
        this.policy = policy;
        this.clock = clock;
    }

    @Transactional
    public AttendanceContextDto initialize(UUID eventId) {
        Event event = managedEvent(eventId);
        policy.mutable(event);
        Attendance context = store.initialize(eventId);
        policy.mutable(managedEvent(eventId));
        return new AttendanceContextDto(context.id(), context.eventId());
    }

    @Transactional
    public AttendanceDayDto configure(UUID eventId, LocalDate date, Set<AttendanceMethod> methods, Instant opensAt, Instant closesAt) {
        Event event = lockManaged(eventId);
        if (date == null || methods == null || methods.isEmpty() || methods.stream().anyMatch(Objects::isNull)
                || opensAt == null || closesAt == null || !opensAt.isBefore(closesAt)
                || !date.equals(opensAt.atZone(AttendancePolicy.ZONE).toLocalDate())
                || closesAt.isAfter(date.plusDays(1).atStartOfDay(AttendancePolicy.ZONE).toInstant())
                || opensAt.isBefore(event.startsAt()) || closesAt.isAfter(event.endsAt()))
            throw error(INVALID_INPUT, "INVALID_WINDOW", "Invalid attendance day or confirmation window");
        Optional<AttendanceDay> existing = store.day(eventId, date);
        existing.ifPresent(d -> store.revokeAccess(d.id()));
        AttendanceDay day = store.saveDay(new AttendanceDay(existing.map(AttendanceDay::id).orElse(null), eventId, date,
                methods, opensAt, closesAt, event.startsAt(), event.endsAt()));
        return view(day, event);
    }

    public List<AttendanceDayDto> days(UUID eventId) {
        Event event = managedEvent(eventId);
        return store.days(eventId).stream().map(d -> view(d, event)).toList();
    }

    public PageDto<AttendanceEntryDto> list(UUID eventId, LocalDate date, AttendanceQuery query) {
        managedEvent(eventId);
        if (query.page() < 0 || query.size() < 1 || query.size() > 200 || query.sort() == null)
            throw error(INVALID_INPUT, "INVALID_QUERY", "Invalid page, size or sort");
        AttendanceDay day = requireDay(eventId, date);
        Map<UUID, AttendanceRecord> records = records(day);
        Map<UUID, List<String>> tags = store.dayTags(day.id());
        Instant now = clock.instant();
        Comparator<AttendanceEntryDto> order = switch (query.sort()) {
            case NAME -> Comparator.comparing(AttendanceEntryDto::displayName, String.CASE_INSENSITIVE_ORDER);
            case STATUS -> Comparator.comparing(AttendanceEntryDto::status);
            case CONFIRMED_AT -> Comparator.comparing(AttendanceEntryDto::confirmedAt, Comparator.nullsLast(Comparator.naturalOrder()));
        };
        if (query.descending()) order = order.reversed();
        order = order.thenComparing(AttendanceEntryDto::userId);
        List<Participant> roster = now.isBefore(day.closesAt()) ? registrations.mainList(eventId)
                : registrations.historicalMainList(eventId, date);
        List<AttendanceEntryDto> entries = roster.stream().map(p -> {
            AttendanceRecord r = records.get(p.id());
            return entry(p, r, day, r == null ? List.of() : tags.getOrDefault(r.id(), List.of()), now);
        }).filter(e -> query.name() == null || e.displayName().toLowerCase(Locale.ROOT).contains(query.name().toLowerCase(Locale.ROOT)))
                .filter(e -> query.participantId() == null || query.participantId().equals(e.userId()))
                .filter(e -> query.status() == null || query.status() == e.status())
                .filter(e -> query.tag() == null || e.tags().contains(query.tag()))
                .sorted(order).toList();
        long offset = (long) query.page() * query.size();
        return new PageDto<>(entries.stream().skip(offset).limit(query.size()).toList(), query.page(), query.size(), entries.size());
    }

    @Transactional
    public AttendanceEntryDto confirmManual(UUID eventId, LocalDate date, UUID userId) {
        Event event = lockManaged(eventId);
        AttendanceDay day = requireDay(eventId, date);
        policy.configured(day, event);
        Participant participant = participant(eventId, userId);
        event = managedEvent(eventId);
        policy.mutable(event);
        policy.configured(day, event);
        Instant now = clock.instant();
        if (!day.methods().contains(AttendanceMethod.MANUAL) || now.isBefore(event.startsAt())
                || date.isAfter(now.atZone(AttendancePolicy.ZONE).toLocalDate()))
            throw error(CONFLICT, "MANUAL_UNAVAILABLE", "Manual confirmation is unavailable for this day");
        return confirmRecord(day, participant, policy.actor().id(), AttendanceMethod.MANUAL, now);
    }

    @Transactional
    public AttendanceEntryDto cancel(UUID eventId, LocalDate date, UUID userId) {
        return edit(eventId, date, userId, old -> old.cancelledAt() != null ? old :
                new AttendanceRecord(old.id(), old.dayId(), old.userId(), old.confirmedAt(), old.method(), old.confirmedBy(),
                        old.note(), clock.instant(), policy.actor().id()));
    }

    @Transactional
    public AttendanceEntryDto note(UUID eventId, LocalDate date, UUID userId, String note) {
        if (note != null && note.length() > 2000) throw error(INVALID_INPUT, "INVALID_NOTE", "Note exceeds 2000 characters");
        return edit(eventId, date, userId, old -> new AttendanceRecord(old.id(), old.dayId(), old   .userId(), old.confirmedAt(),
                old.method(), old.confirmedBy(), note, old.cancelledAt(), old.cancelledBy()));
    }

    @Transactional
    public AttendanceEntryDto assignTags(UUID eventId, LocalDate date, UUID userId, List<UUID> tagIds) {
        lockManaged(eventId);
        AttendanceDay day = requireDay(eventId, date);
        Participant participant = participant(eventId, userId);
        Set<UUID> allowed = new HashSet<>(store.eventTags(eventId).stream().map(AttendanceTag::id).toList());
        if (tagIds == null || tagIds.size() > 100 || !allowed.containsAll(tagIds))
            throw error(INVALID_INPUT, "INVALID_TAGS", "All tags must belong to this event");
        AttendanceRecord record = store.record(day.id(), userId).orElseGet(() -> empty(day, userId));
        policy.mutable(managedEvent(eventId));
        record = store.saveRecord(record);
        store.setTags(record.id(), tagIds);
        return entry(participant, record, day, store.tags(record.id()), clock.instant());
    }

    private AttendanceEntryDto edit(UUID eventId, LocalDate date, UUID userId, UnaryOperator<AttendanceRecord> change) {
        lockManaged(eventId);
        AttendanceDay day = requireDay(eventId, date);
        Participant participant = participant(eventId, userId);
        AttendanceRecord old = store.record(day.id(), userId).orElseGet(() -> empty(day, userId));
        policy.mutable(managedEvent(eventId));
        AttendanceRecord saved = store.saveRecord(change.apply(old));
        return entry(participant, saved, day, store.tags(saved.id()), clock.instant());
    }

    public List<AttendanceTagDto> tags(UUID eventId) {
        managedEvent(eventId);
        return store.eventTags(eventId).stream().map(t -> new AttendanceTagDto(t.id(), t.eventId(), t.name())).toList();
    }
    @Transactional
    public AttendanceTagDto createTag(UUID eventId, String name) {
        lockManaged(eventId);
        AttendanceTag tag = store.addTag(eventId, tagName(name));
        return new AttendanceTagDto(tag.id(), tag.eventId(), tag.name());
    }
    @Transactional
    public void renameTag(UUID eventId, UUID tagId, String name) {
        lockManaged(eventId);
        if (!store.renameTag(eventId, tagId, tagName(name))) throw error(NOT_FOUND, "TAG_NOT_FOUND", "Tag not found");
    }
    @Transactional
    public void deleteTag(UUID eventId, UUID tagId) {
        lockManaged(eventId);
        if (!store.deleteTag(eventId, tagId)) throw error(NOT_FOUND, "TAG_NOT_FOUND", "Tag not found");
    }
    private String tagName(String name) {
        if (name == null || name.isBlank() || name.strip().length() > 80)
            throw error(INVALID_INPUT, "INVALID_TAG", "Tag name must contain 1 to 80 characters");
        return name.strip();
    }

    @Transactional
    public IssuedConfirmationAccessDto issueAccess(UUID eventId, LocalDate date, AttendanceMethod method, Instant expiresAt) {
        Event event = lockManaged(eventId);
        AttendanceDay day = requireDay(eventId, date);
        policy.configured(day, event);
        if (method == null || method == AttendanceMethod.MANUAL || !day.methods().contains(method)
                || expiresAt == null || !expiresAt.isAfter(clock.instant()) || !expiresAt.isAfter(day.opensAt())
                || expiresAt.isAfter(day.closesAt()))
            throw error(INVALID_INPUT, "INVALID_ACCESS", "Invalid method or access expiry");
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        store.revokeAccess(day.id(), method);
        UUID id = store.createAccess(
                new ConfirmationAccess(null, day.id(), method, hash(token), expiresAt, false)
        );
        return new IssuedConfirmationAccessDto(id, method, token, "/attendance/confirm#token=" + token, expiresAt);
    }
    @Transactional
    public void revokeAccess(UUID eventId, LocalDate date) {
        lockManaged(eventId);
        store.revokeAccess(requireDay(eventId, date).id());
    }

    public ConfirmationAccessPreviewDto preview(String token) {
        policy.actor();
        ConfirmationAccess access = requireAccess(token);
        AttendanceDay day = store.day(access.dayId()).orElseThrow();
        Event event = events.get(day.eventId());
        validateAccess(access, day, event, false);
        return new ConfirmationAccessPreviewDto(day.eventId(), day.date(), access.method(), day.opensAt(), day.closesAt(), access.expiresAt());
    }

    @Transactional
    public AttendanceHistoryDayDto confirm(String token) {
        Actor actor = policy.actor();
        validateTokenFormat(token);
        // A scalar lookup avoids loading entities into the JPA persistence context before the lock.
        UUID eventId = store.eventIdForAccess(hash(token))
                .orElseThrow(() -> error(NOT_FOUND, "ACCESS_NOT_FOUND", "Confirmation access not found"));
        store.lock(eventId);
        // Re-read after acquiring the lock: configuration or token rotation may have won the race.
        ConfirmationAccess access = requireAccess(token);
        AttendanceDay day = store.day(access.dayId()).orElseThrow();
        Event event = events.get(day.eventId());
        validateAccess(access, day, event, true);
        Participant participant = participant(day.eventId(), actor.id());
        // The roster adapter may be slow. Revalidate time and event metadata immediately before writing.
        event = events.get(day.eventId());
        Instant confirmedAt = validateAccess(access, day, event, true);
        AttendanceEntryDto result = confirmRecord(day, participant, actor.id(), access.method(), confirmedAt);
        return new AttendanceHistoryDayDto(day.eventId(), day.date(), result.status(), result.confirmedAt(), result.method());
    }
    @Transactional
    public AttendanceHistoryDayDto cancelOwn(UUID eventId, LocalDate date) {
        Actor actor = policy.actor();
        policy.mutable(events.get(eventId));
        store.lock(eventId);
        policy.mutable(events.get(eventId));
        AttendanceDay day = requireDay(eventId, date);
        UUID dayId = day.id();
        AttendanceRecord record = store.record(dayId, actor.id())
                .orElseThrow(() -> error(NOT_FOUND, "RECORD_NOT_FOUND", "Own attendance record not found"));
        if (record.active()) {
            record = store.saveRecord(new AttendanceRecord(record.id(), record.dayId(), record.userId(), record.confirmedAt(),
                    record.method(), record.confirmedBy(), record.note(), clock.instant(), actor.id()));
        }
        return new AttendanceHistoryDayDto(eventId, date, record.status(clock.instant(), day.closesAt()), record.confirmedAt(), record.method());
    }

    private Instant validateAccess(ConfirmationAccess access, AttendanceDay day, Event event, boolean requireOpen) {
        policy.mutable(event);
        policy.configured(day, event);
        Instant now = clock.instant();
        if (access.revoked() || !now.isBefore(access.expiresAt()) || !day.methods().contains(access.method())
                || !now.isBefore(day.closesAt()) || (requireOpen && (now.isBefore(day.opensAt()) || now.isBefore(event.startsAt()))))
            throw error(CONFLICT, "ACCESS_UNAVAILABLE", "Confirmation access is unavailable");
        return now;
    }
    private AttendanceEntryDto confirmRecord(AttendanceDay day, Participant p, UUID actorId, AttendanceMethod method, Instant now) {
        AttendanceRecord old = store.record(day.id(), p.id()).orElseGet(() -> empty(day, p.id()));
        AttendanceRecord saved = old.active() ? old : store.saveRecord(new AttendanceRecord(old.id(), day.id(), p.id(), now,
                method, actorId, old.note(), null, null));
        return entry(p, saved, day, store.tags(saved.id()), now);
    }
    private void validateTokenFormat(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}"))
            throw error(NOT_FOUND, "ACCESS_NOT_FOUND", "Confirmation access not found");
    }
    private ConfirmationAccess requireAccess(String token) {
        validateTokenFormat(token);
        return store.access(hash(token)).orElseThrow(() -> error(NOT_FOUND, "ACCESS_NOT_FOUND", "Confirmation access not found"));
    }
    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 unavailable", e); }
    }

    public List<AttendanceHistoryDayDto> ownHistory(UUID eventId) {
        return history(policy.actor().id(), eventId);
    }
    // Used by the reporting facade after its administrator check.
    List<AttendanceHistoryDayDto> history(UUID userId, UUID eventId) {
        List<AttendanceHistoryDayDto> result = new ArrayList<>();
        Instant now = clock.instant();
        for (UUID id : registrations.historicalEventIds(userId)) {
            if (eventId != null && !eventId.equals(id)) continue;
            for (AttendanceDay day : store.days(id)) {
                boolean eligible = registrations.historicalMainList(id, day.date()).stream().anyMatch(p -> p.id().equals(userId));
                if (!eligible) continue;
                AttendanceRecord record = store.record(day.id(), userId).orElse(null);
                result.add(new AttendanceHistoryDayDto(id, day.date(), status(record, day, now), record == null ? null : record.confirmedAt(),
                        record == null ? null : record.method()));
            }
        }
        return result.stream().sorted(Comparator.comparing(AttendanceHistoryDayDto::date).reversed().thenComparing(AttendanceHistoryDayDto::eventId)).toList();
    }
    private Event managedEvent(UUID eventId) {
        policy.actor();
        Event event = events.get(eventId);
        policy.organizer(event);
        return event;
    }
    private Event lockManaged(UUID eventId) {
        Event event = managedEvent(eventId);
        policy.mutable(event);
        store.initialize(eventId);
        store.lock(eventId);
        event = managedEvent(eventId);
        policy.mutable(event);
        return event;
    }
    private Participant participant(UUID eventId, UUID userId) {
        return registrations.mainList(eventId).stream().filter(p -> p.id().equals(userId)).findFirst()
                .orElseThrow(() -> error(FORBIDDEN, "MAIN_LIST_REQUIRED", "Participant is not on the main registration list"));
    }
    private AttendanceDay requireDay(UUID eventId, LocalDate date) {
        return store.day(eventId, date).orElseThrow(() -> error(NOT_FOUND, "DAY_NOT_FOUND", "Attendance day not found"));
    }
    private AttendanceRecord empty(AttendanceDay day, UUID userId) {
        return new AttendanceRecord(null, day.id(), userId, null, null, null, null, null, null);
    }
    private AttendanceDayDto view(AttendanceDay day, Event event) {
        return new AttendanceDayDto(day.id(), day.eventId(), day.date(), day.methods(), day.opensAt(), day.closesAt(), policy.current(day, event));
    }
    private Map<UUID, AttendanceRecord> records(AttendanceDay day) {
        Map<UUID, AttendanceRecord> result = new HashMap<>();
        store.records(day.id()).forEach(r -> result.put(r.userId(), r));
        return result;
    }
    static AttendanceStatus status(AttendanceRecord record, AttendanceDay day, Instant now) {
        return record == null ? (now.isBefore(day.closesAt()) ? AttendanceStatus.PENDING : AttendanceStatus.ABSENT) : record.status(now, day.closesAt());
    }
    private AttendanceEntryDto entry(Participant p, AttendanceRecord r, AttendanceDay day, List<String> tags, Instant now) {
        return new AttendanceEntryDto(p.id(), p.displayName(), status(r, day, now), r == null ? null : r.confirmedAt(),
                r == null ? null : r.method(), r == null ? null : r.confirmedBy(), r == null ? null : r.cancelledAt(),
                r == null ? null : r.cancelledBy(), r == null ? null : r.note(), tags);
    }
    private AttendanceException error(AttendanceException.Kind kind, String code, String message) {
        return new AttendanceException(kind, code, message);
    }
}
