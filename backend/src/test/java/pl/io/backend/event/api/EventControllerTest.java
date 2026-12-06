package pl.io.backend.event.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.junit.jupiter.api.BeforeEach;
import pl.io.backend.event.support.TestUsers;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EventControllerTest {

    @Autowired TestUsers users;
    String ORGANIZER;
    String OTHER_ORGANIZER;

    @BeforeEach
    void createUsers() {
        ORGANIZER = users.organizer().toString();
        OTHER_ORGANIZER = users.organizer().toString();
    }

    @Autowired MockMvc mockMvc;

    @Test
    void createEventReturns201AndTheEvent() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(CurrentUser.HEADER, ORGANIZER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validJson("Java lecture")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Java lecture"))
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.ownerId").value(ORGANIZER));
    }

    @Test
    void missingFieldsReturn400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/events")
                        .header(CurrentUser.HEADER, ORGANIZER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"\", \"limit\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.limit").exists())
                .andExpect(jsonPath("$.errors.startDate").exists());
    }

    @Test
    void withoutUserHeaderReturns403() throws Exception {
        mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validJson("Java lecture")))
                .andExpect(status().isForbidden());
    }

    @Test
    void draftIsHiddenFromGuestButVisibleToOwner() throws Exception {
        String id = createDraft();

        mockMvc.perform(get("/api/events/" + id))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/events/" + id).header(CurrentUser.HEADER, ORGANIZER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void publishingTwiceReturns409() throws Exception {
        String id = createDraft();

        mockMvc.perform(post("/api/events/" + id + "/publish").header(CurrentUser.HEADER, ORGANIZER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        mockMvc.perform(post("/api/events/" + id + "/publish").header(CurrentUser.HEADER, ORGANIZER))
                .andExpect(status().isConflict());
    }

    @Test
    void otherOrganizerCannotDeleteEvent() throws Exception {
        String id = createDraft();

        mockMvc.perform(delete("/api/events/" + id).header(CurrentUser.HEADER, OTHER_ORGANIZER))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/events/" + id).header(CurrentUser.HEADER, ORGANIZER))
                .andExpect(status().isNoContent());
    }

    @Test
    void unknownEventReturns404AndBadIdReturns400() throws Exception {
        mockMvc.perform(get("/api/events/" + UUID.randomUUID()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/events/not-a-uuid"))
                .andExpect(status().isBadRequest());
    }

    private String createDraft() throws Exception {
        String json = mockMvc.perform(post("/api/events/drafts")
                        .header(CurrentUser.HEADER, ORGANIZER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validJson("Draft")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
    }

    private String validJson(String name) {
        Instant start = Instant.now().plus(Duration.ofDays(3)).truncatedTo(ChronoUnit.SECONDS);
        Instant end = start.plus(Duration.ofHours(2));
        return """
                {
                  "name": "%s",
                  "limit": 30,
                  "startDate": "%s",
                  "endDate": "%s",
                  "requirements": [ { "type": "STUDENTS" } ]
                }
                """.formatted(name, start, end);
    }
}