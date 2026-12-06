package pl.io.backend.event.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import pl.io.backend.event.domain.enums.EventStatus;
import pl.io.backend.event.integration.provided.EventFilter;
import pl.io.backend.event.integration.provided.EventInfo;
import pl.io.backend.event.integration.required.TemporaryUserProvider;
import pl.io.backend.event.repository.EventRepository;
import pl.io.backend.event.service.exception.EventNotFoundException;
import pl.io.backend.event.support.TestUsers;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class EventQueryServiceTest {

    @Autowired EventService eventService;
    @Autowired EventQueryService queryService;
    @Autowired EventRepository eventRepository;

    static final UUID CAT_JAVA = UUID.randomUUID();
    static final UUID CAT_OTHER = UUID.randomUUID();

    @Autowired
    TestUsers users;
    UUID ORGANIZER;
    UUID ORGANIZER_2;
    UUID ADMIN;

    Instant inAWeek = Instant.now().plus(Duration.ofDays(7));
    UUID javaEventId;
    UUID draftId;

    @BeforeEach
    void prepareData() {
        ORGANIZER = users.organizer();
        ORGANIZER_2 = users.organizer();
        ADMIN = users.admin();
        eventRepository.deleteAll();
        javaEventId = eventService.createEvent(ORGANIZER, data("Lecture", inAWeek, Set.of(CAT_JAVA))).getId();
        eventService.createEvent(ORGANIZER_2, data("Workshop", inAWeek.plus(Duration.ofDays(1)), Set.of(CAT_OTHER)));
        draftId = eventService.saveDraft(ORGANIZER, data("Draft", inAWeek, Set.of(CAT_JAVA))).getId();
    }

    @Test
    void noFilterReturnsEverythingExceptDrafts() {
        List<EventInfo> result = queryService.getEvents(EventFilter.none());
        assertThat(result).extracting(EventInfo::name)
                .containsExactly("Lecture", "Workshop");
    }

    @Test
    void filtersByTextAndCategory() {
        var byText = new EventFilter("work", null, null, null, null, null, null);
        assertThat(queryService.getEvents(byText)).extracting(EventInfo::name)
                .containsExactly("Workshop");

        var byCategory = new EventFilter(null, null, null, CAT_JAVA, null, null, null);
        assertThat(queryService.getEvents(byCategory)).extracting(EventInfo::name)
                .containsExactly("Lecture");
    }

    @Test
    void filtersByStatusAndDate() {
        var draftsOnly = new EventFilter(null, null, null, null, null, null, Set.of(EventStatus.DRAFT));
        assertThat(queryService.getEvents(draftsOnly)).extracting(EventInfo::name)
                .containsExactly("Draft");

        var untilTomorrow = new EventFilter(null, null, Instant.now().plus(Duration.ofDays(1)), null, null, null, null);
        assertThat(queryService.getEvents(untilTomorrow)).isEmpty();
    }

    @Test
    void draftIsVisibleOnlyToOwnerAndAdmin() {
        assertThatThrownBy(() -> queryService.getEvent(draftId)).isInstanceOf(EventNotFoundException.class);
        assertThatThrownBy(() -> queryService.getEventDetails(null, draftId)).isInstanceOf(EventNotFoundException.class);
        assertThat(queryService.getEventDetails(ORGANIZER, draftId).name()).isEqualTo("Draft");
        assertThat(queryService.getEventDetails(ADMIN, draftId).name()).isEqualTo("Draft");
        assertThat(queryService.getEventDetails(null, javaEventId).name()).isEqualTo("Lecture");
    }

    @Test
    void myEvents() {
        assertThat(queryService.getMyEvents(ORGANIZER)).extracting(EventInfo::name)
                .containsExactlyInAnyOrder("Lecture", "Draft");
        assertThat(queryService.getMyEvents(ADMIN)).hasSize(3);
    }

    private EventData data(String name, Instant start, Set<UUID> categoryIds) {
        return new EventData(name, null, null, 20, start, start.plus(Duration.ofHours(2)),
                null, categoryIds, List.of());
    }
}
