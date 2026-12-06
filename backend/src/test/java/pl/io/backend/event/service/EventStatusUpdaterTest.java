package pl.io.backend.event.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import pl.io.backend.event.domain.Event;
import pl.io.backend.event.domain.enums.EventStatus;
import pl.io.backend.event.repository.EventRepository;
import org.junit.jupiter.api.BeforeEach;
import pl.io.backend.event.support.TestUsers;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class EventStatusUpdaterTest {

    @Autowired TestUsers users;
    UUID ORGANIZER;

    @BeforeEach
    void createUsers() {
        ORGANIZER = users.organizer();
    }

    @Autowired EventService eventService;
    @Autowired EventStatusUpdater statusUpdater;
    @Autowired EventRepository eventRepository;

    Instant start = Instant.now().plus(Duration.ofDays(2));
    Instant end = start.plus(Duration.ofHours(2));

    @Test
    void eventStartsWhenStartDatePasses() {
        Event event = eventService.createEvent(ORGANIZER, data());

        statusUpdater.updateStatuses(start.plus(Duration.ofMinutes(1)));

        assertThat(reload(event).getStatus()).isEqualTo(EventStatus.IN_PROGRESS);
    }

    @Test
    void eventEndsWhenEndDatePasses() {
        Event event = eventService.createEvent(ORGANIZER, data());

        statusUpdater.updateStatuses(end.plus(Duration.ofMinutes(1)));

        assertThat(reload(event).getStatus()).isEqualTo(EventStatus.ENDED);
    }

    @Test
    void endedEventIsArchivedAfterAWeek() {
        Event event = eventService.createEvent(ORGANIZER, data());
        statusUpdater.updateStatuses(end.plus(Duration.ofMinutes(1)));

        statusUpdater.updateStatuses(end.plus(Duration.ofDays(8)));

        assertThat(reload(event).getStatus()).isEqualTo(EventStatus.ARCHIVED);
    }

    @Test
    void draftAndCancelledEventsDoNotStart() {
        Event draft = eventService.saveDraft(ORGANIZER, data());
        Event cancelled = eventService.createEvent(ORGANIZER, data());
        eventService.cancelEvent(ORGANIZER, cancelled.getId());

        statusUpdater.updateStatuses(start.plus(Duration.ofMinutes(1)));

        assertThat(reload(draft).getStatus()).isEqualTo(EventStatus.DRAFT);
        assertThat(reload(cancelled).getStatus()).isEqualTo(EventStatus.CANCELLED);
    }

    @Test
    void nothingChangesBeforeStart() {
        Event event = eventService.createEvent(ORGANIZER, data());

        statusUpdater.updateStatuses(start.minus(Duration.ofMinutes(1)));

        assertThat(reload(event).getStatus()).isEqualTo(EventStatus.PUBLISHED);
    }

    private Event reload(Event event) {
        return eventRepository.findById(event.getId()).orElseThrow();
    }

    private EventData data() {
        return new EventData("Lecture", null, null, 20, start, end, null, Set.of(), List.of());
    }
}