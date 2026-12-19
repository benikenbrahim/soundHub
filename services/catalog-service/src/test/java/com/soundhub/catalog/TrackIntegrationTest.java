package com.soundhub.catalog;

import com.jayway.jsonpath.JsonPath;
import com.soundhub.catalog.application.port.out.TrackRepository;
import com.soundhub.catalog.domain.model.Track;
import com.soundhub.catalog.domain.model.TrackMetadata;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "SOUNDHUB_INTERNAL_TOKEN=local-test-internal-token-00000000000",
        "spring.datasource.url=jdbc:h2:mem:catalog_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration"
})
@AutoConfigureMockMvc
@Transactional
class TrackIntegrationTest {

    @org.springframework.boot.test.context.TestConfiguration
    static class TrustedGateway {
        @org.springframework.context.annotation.Bean
        org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer identity() {
            return builder -> builder.defaultRequest(get("/")
                    .header("X-SoundHub-Token", "local-test-internal-token-00000000000")
                    .header("X-SoundHub-Uid", "test-owner")
                    .header("X-SoundHub-Role", "ADMIN"));
        }
    }

    private static final String TRACKS = "/api/v1/tracks";
    private static final String PREMIUM_TRACK = """
            {"title":"100%_Live","artist":"Mia Evans","genre":"Afro Pop",
             "description":"A live recording","classification":"PREMIUM"}
            """;
    private static final String FREE_TRACK = """
            {"title":"Night Session","artist":"Mia Evans Trio","genre":"Afro Pop Jazz"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TrackRepository repository;

    @Test
    void staleWritesCannotUndoAnArchive() {
        TrackMetadata metadata = new TrackMetadata("Original", "Mia", "Jazz", null, null);
        Track draft = repository.save(Track.createDraft(metadata));
        repository.save(draft.archive());

        assertThatThrownBy(() -> repository.save(draft.publish()))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    void savesMetadataAndStatusAcrossRequests() throws Exception {
        String id = create("""
                {"title":"First draft"}
                """);
        mockMvc.perform(get(TRACKS + "/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.classification").value("FREE"))
                .andExpect(jsonPath("$.status").value("DRAFT"));
        mockMvc.perform(post(TRACKS + "/{id}/publish", id))
                .andExpect(status().isConflict());

        mockMvc.perform(put(TRACKS + "/{id}", id).contentType(APPLICATION_JSON).content(PREMIUM_TRACK))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
        changeStatus(id, "publish", "PUBLISHED");
        mockMvc.perform(get(TRACKS + "/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("100%_Live"))
                .andExpect(jsonPath("$.artist").value("Mia Evans"))
                .andExpect(jsonPath("$.genre").value("Afro Pop"))
                .andExpect(jsonPath("$.description").value("A live recording"))
                .andExpect(jsonPath("$.classification").value("PREMIUM"))
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        changeStatus(id, "unpublish", "DRAFT");
        mockMvc.perform(get(TRACKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        changeStatus(id, "archive", "ARCHIVED");
        mockMvc.perform(post(TRACKS + "/{id}/publish", id))
                .andExpect(status().isConflict());
        mockMvc.perform(put(TRACKS + "/{id}", id).contentType(APPLICATION_JSON).content(FREE_TRACK))
                .andExpect(status().isConflict());
        mockMvc.perform(get(TRACKS + "/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"))
                .andExpect(jsonPath("$.title").value("100%_Live"));
    }

    @Test
    void searchesOnlyPublishedTracksAndTreatsWildcardsAsText() throws Exception {
        String premium = create(PREMIUM_TRACK);
        String free = create(FREE_TRACK);
        changeStatus(premium, "publish", "PUBLISHED");
        changeStatus(free, "publish", "PUBLISHED");
        create(PREMIUM_TRACK);

        mockMvc.perform(get(TRACKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", containsInAnyOrder(premium, free)));
        assertOnlyMatch("q", "iVe", premium);
        assertOnlyMatch("q", "ANS tr", free);
        assertOnlyMatch("q", "%", premium);
        assertOnlyMatch("q", "_", premium);
        assertOnlyMatch("artist", "mia EVANS", premium);
        assertOnlyMatch("genre", "AFRO pop", premium);
        assertOnlyMatch("classification", "FREE", free);
        assertOnlyMatch("classification", "premium", premium);
        mockMvc.perform(get(TRACKS).param("artist", "Mia Evans").param("classification", "FREE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        assertThat(List.of(firstIdOnPage(0), firstIdOnPage(1)))
                .containsExactlyInAnyOrder(premium, free);

        changeStatus(premium, "archive", "ARCHIVED");
        mockMvc.perform(get(TRACKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(free)));
    }

    @ParameterizedTest
    @CsvSource({"page,-1", "size,0", "size,101", "classification,UNKNOWN"})
    void rejectsInvalidSearchParameters(String name, String value) throws Exception {
        mockMvc.perform(get(TRACKS).param(name, value)).andExpect(status().isBadRequest());
    }

    @Test
    void returnsNotFoundForUnknownTrack() throws Exception {
        mockMvc.perform(get(TRACKS + "/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
    }

    private String create(String body) throws Exception {
        String response = mockMvc.perform(post(TRACKS).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.id");
    }

    private void changeStatus(String id, String action, String expectedStatus) throws Exception {
        mockMvc.perform(post(TRACKS + "/{id}/{action}", id, action))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(expectedStatus));
    }

    private void assertOnlyMatch(String name, String value, String expectedId) throws Exception {
        mockMvc.perform(get(TRACKS).param(name, value))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(expectedId)));
    }

    private String firstIdOnPage(int page) throws Exception {
        String response = mockMvc.perform(get(TRACKS).param("page", String.valueOf(page)).param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$[0].id");
    }
}
