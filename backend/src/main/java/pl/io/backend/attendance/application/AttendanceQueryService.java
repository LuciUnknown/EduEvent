package pl.io.backend.attendance.application;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.io.backend.attendance.api.AttendanceQueries;
import pl.io.backend.attendance.api.dto.AttendanceHistoryDayDto;
import pl.io.backend.attendance.api.dto.AttendanceStatisticsDto;
import pl.io.backend.attendance.api.dto.DailyAttendanceDto;
import pl.io.backend.attendance.application.port.AttendancePersistence;
import pl.io.backend.attendance.application.port.EventProviderInt;
import pl.io.backend.attendance.application.port.RegistrationProvider;
import pl.io.backend.attendance.application.port.model.Event;
import pl.io.backend.attendance.application.port.model.Participant;
import pl.io.backend.attendance.domain.AttendanceDay;
import pl.io.backend.attendance.domain.AttendanceStatus;

import static pl.io.backend.attendance.application.AttendanceException.Kind.INVALID_INPUT;

@Service
@Transactional(readOnly = true)
public class AttendanceQueryService implements AttendanceQueries {
    private final AttendancePersistence store;
    private final RegistrationProvider registrations;
    private final EventProviderInt events;
    private final AttendancePolicy policy;
    private final AttendanceService attendance;
    private final Clock clock;
    public AttendanceQueryService(AttendancePersistence store, RegistrationProvider registrations, EventProviderInt events,
                                  AttendancePolicy policy, AttendanceService attendance, Clock clock) {
        this.store = store; this.registrations = registrations; this.events = events;
        this.policy = policy; this.attendance = attendance; this.clock = clock;
    }
    @Override public List<DailyAttendanceDto> read(UUID eventId) {
        policy.actor();
        policy.organizer(events.get(eventId));
        Instant now = clock.instant();
        return store.days(eventId).stream().map(d -> daily(d, now)).toList();
    }
    @Override public List<AttendanceHistoryDayDto> findByUserId(UUID userId) {
        policy.admin();
        return attendance.history(userId, null);
    }
    @Override public AttendanceStatisticsDto statistics(Instant from, Instant to) {
        policy.admin();
        if (from == null || to == null || !from.isBefore(to))
            throw new AttendanceException(INVALID_INPUT, "INVALID_PERIOD", "Expected from < to");
        Instant now = clock.instant();
        long eligible = 0;
        long present = 0;
        Map<UUID, Long> counts = new HashMap<>();
        for (AttendanceDay day : store.closedDays(from, to, now)) {
            Event event = events.get(day.eventId());
            if (event.cancelled() || !policy.reportable(day, event)) continue;
            DailyAttendanceDto daily = daily(day, now);
            eligible += daily.eligible();
            present += daily.present();
            counts.merge(day.eventId(), daily.present(), Long::sum);
        }
        return new AttendanceStatisticsDto(eligible, present, eligible == 0 ? null : (double) present / eligible, Map.copyOf(counts));
    }
    private DailyAttendanceDto daily(AttendanceDay day, Instant now) {
        Map<UUID, AttendanceStatus> statuses = new HashMap<>();
        store.records(day.id()).forEach(r -> statuses.put(r.userId(), r.status(now, day.closesAt())));
        List<Participant> roster = now.isBefore(day.closesAt()) ? registrations.mainList(day.eventId())
                : registrations.historicalMainList(day.eventId(), day.date());
        AttendanceStatus missing = now.isBefore(day.closesAt()) ? AttendanceStatus.PENDING : AttendanceStatus.ABSENT;
        long present = roster.stream().filter(p -> statuses.getOrDefault(p.id(), missing) == AttendanceStatus.PRESENT).count();
        long pending = roster.stream().filter(p -> statuses.getOrDefault(p.id(), missing) == AttendanceStatus.PENDING).count();
        return new DailyAttendanceDto(day.eventId(), day.date(), roster.size(), present, pending, roster.size() - present - pending);
    }
}
