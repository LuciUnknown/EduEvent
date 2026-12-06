package pl.io.backend.event.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import pl.io.backend.event.domain.Event;
import pl.io.backend.event.domain.enums.EventStatus;
import pl.io.backend.event.domain.enums.RequirementType;
import pl.io.backend.event.repository.EventRepository;
import org.junit.jupiter.api.BeforeEach;
import pl.io.backend.event.support.TestUsers;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.util.UUID;
import pl.io.backend.event.service.exception.EventAccessDeniedException;
import pl.io.backend.event.service.exception.EventStateException;
import pl.io.backend.event.service.exception.EventValidationException;

@SpringBootTest
@Transactional
class EventServiceFlowTest {

    @Autowired TestUsers users;

    UUID ADMIN;
    UUID ORGANIZER;
    UUID OTHER_ORGANIZER;

    @BeforeEach
    void createUsers() {
        ADMIN = users.admin();
        ORGANIZER = users.organizer();
        OTHER_ORGANIZER = users.organizer();
    }

    @Autowired EventService eventService;
    @Autowired EventRepository eventRepository;

    Instant inThreeDays = Instant.now().plus(Duration.ofDays(3));

    @Test
    void draftCanBeEditedAndPublished() {
        Event draft = eventService.saveDraft(ORGANIZER, data(inThreeDays));
        assertThat(draft.getStatus()).isEqualTo(EventStatus.DRAFT);
        assertThat(draft.getRequirements()).hasSize(1);

        eventService.updateEvent(ORGANIZER, draft.getId(), data(inThreeDays.plusSeconds(60)));
        Event published = eventService.publishEvent(ORGANIZER, draft.getId());

        assertThat(published.getStatus()).isEqualTo(EventStatus.PUBLISHED);
    }

    @Test
    void organizerCannotEditSomeoneElsesEventButAdminCan() {
        Event event = eventService.createEvent(ORGANIZER, data(inThreeDays));

        assertThatThrownBy(() -> eventService.updateEvent(OTHER_ORGANIZER, event.getId(), data(inThreeDays)))
                .isInstanceOf(EventAccessDeniedException.class);

        eventService.updateEvent(ADMIN, event.getId(), data(inThreeDays.plusSeconds(60)));
    }

    @Test
    void allowedAndForbiddenStatusChanges() {
        Event event = eventService.createEvent(ORGANIZER, data(inThreeDays));

        eventService.changeStatus(ORGANIZER, event.getId(), EventStatus.REGISTRATION_OPEN);
        assertThat(event.getStatus()).isEqualTo(EventStatus.REGISTRATION_OPEN);

        assertThatThrownBy(() -> eventService.changeStatus(ORGANIZER, event.getId(), EventStatus.ENDED))
                .isInstanceOf(EventStateException.class);
    }

    @Test
    void cancelledEventCannotBeEditedButCanBeArchived() {
        Event event = eventService.createEvent(ORGANIZER, data(inThreeDays));
        eventService.cancelEvent(ORGANIZER, event.getId());

        assertThatThrownBy(() -> eventService.updateEvent(ORGANIZER, event.getId(), data(inThreeDays)))
                .isInstanceOf(EventStateException.class);

        eventService.archiveEvent(ORGANIZER, event.getId());
        assertThat(event.getStatus()).isEqualTo(EventStatus.ARCHIVED);
    }

    @Test
    void activeEventCannotBeArchived() {
        Event event = eventService.createEvent(ORGANIZER, data(inThreeDays));

        assertThatThrownBy(() -> eventService.archiveEvent(ORGANIZER, event.getId()))
                .isInstanceOf(EventStateException.class);
    }

    @Test
    void dateValidation() {
        Instant yesterday = Instant.now().minus(Duration.ofDays(1));
        assertThatThrownBy(() -> eventService.createEvent(ORGANIZER, data(yesterday)))
                .isInstanceOf(EventValidationException.class);

        EventData endBeforeStart = new EventData("Lecture", null, null, 30,
                inThreeDays, inThreeDays.minusSeconds(60), null, Set.of(), List.of());
        assertThatThrownBy(() -> eventService.createEvent(ORGANIZER, endBeforeStart))
                .isInstanceOf(EventValidationException.class);
    }

    @Test
    void duplicateReturnsDataForTheForm() {
        Event event = eventService.createEvent(ORGANIZER, data(inThreeDays));

        EventData copy = eventService.duplicateEvent(ORGANIZER, event.getId());

        assertThat(copy.name()).isEqualTo("Lecture (kopia)");
        assertThat(copy.requirements()).hasSize(1);
    }

    @Test
    void deleteEvent() {
        Event event = eventService.createEvent(ORGANIZER, data(inThreeDays));

        eventService.deleteEvent(ORGANIZER, event.getId());

        assertThat(eventRepository.findById(event.getId())).isEmpty();
    }

    private EventData data(Instant start) {
        return new EventData("Lecture", "description", null, 30, start, start.plusSeconds(7200), null,
                Set.of(UUID.randomUUID()), List.of(new EventData.RequirementData(RequirementType.STUDENTS, null)));
    }
}
