package com.soundhub.catalog.infrastructure.adapter.in.web;

import com.soundhub.catalog.application.port.out.TrackRepository;
import com.soundhub.catalog.infrastructure.config.TrackConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TrackController.class)
@Import(TrackConfiguration.class)
class TrackControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private com.soundhub.access.ServiceAccess access;

    @MockitoBean
    private TrackRepository trackRepository;

    @MockitoBean
    private com.soundhub.catalog.application.port.out.StudioRepository studio;

    @Test
    void returnsCreatedWithTheDraftTrack() throws Exception {
        when(trackRepository.save(any())).thenAnswer(call -> call.getArgument(0));

        mockMvc.perform(post("/api/v1/tracks").header("X-SoundHub-Uid", "test-artist")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Night Session"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.title").value("Night Session"))
                .andExpect(jsonPath("$.classification").value("FREE"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());

        verify(trackRepository).save(argThat(track -> track.title().equals("Night Session")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"title\":\"Song\",\"artist\":false}",
            "{\"title\":\"Song\",\"genre\":123}",
            "{\"title\":\"Song\",\"description\":[]}",
            "{\"title\":\"Song\",\"classification\":0}",
            "{\"title\":\"Song\",\"classification\":\"OTHER\"}",
            "{\"title\":\"Song\",\"status\":\"PUBLISHED\"}"
    })
    void rejectsInvalidTypesAndClientProvidedStatus(String body) throws Exception {
        mockMvc.perform(post("/api/v1/tracks").header("X-SoundHub-Uid", "test-artist").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(trackRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"title\":null}", "{\"title\":\"\"}",
            "{\"title\":\"   \"}", "{\"title\":123}"})
    void returnsBadRequestForInvalidTitle(String body) throws Exception {
        mockMvc.perform(post("/api/v1/tracks").header("X-SoundHub-Uid", "test-artist")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Track title must be a non-blank string."));

        verifyNoInteractions(trackRepository);
    }

    @Test
    void returnsBadRequestForOverlongTitle() throws Exception {
        String body = """
                {"title":"%s"}
                """.formatted("a".repeat(201));

        mockMvc.perform(post("/api/v1/tracks").header("X-SoundHub-Uid", "test-artist")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Track title must be at most 200 characters."));

        verifyNoInteractions(trackRepository);
    }
}
