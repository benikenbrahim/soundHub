package com.soundhub.catalog.domain.model;

import com.soundhub.catalog.domain.exception.InvalidTrackTitleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TrackTest {

    @Test
    void createsDraftWithIdAndCreationTime() {
        Track track = Track.createDraft("Night Session");

        assertEquals("Night Session", track.title());
        assertEquals(TrackStatus.DRAFT, track.status());
        assertNotNull(track.id());
        assertNotNull(track.createdAt());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void rejectsMissingOrBlankTitle(String title) {
        assertThrows(InvalidTrackTitleException.class, () -> Track.createDraft(title));
    }

    @Test
    void acceptsTitleWithExactlyTwoHundredCharacters() {
        String title = "a".repeat(200);

        assertEquals(title, Track.createDraft(title).title());
    }

    @Test
    void rejectsTitleWithMoreThanTwoHundredCharacters() {
        assertThrows(InvalidTrackTitleException.class, () -> Track.createDraft("a".repeat(201)));
    }

    @Test
    void countsSupplementaryUnicodeCharactersOnce() {
        String title = "🎵".repeat(200);

        assertEquals(title, Track.createDraft(title).title());
        assertThrows(InvalidTrackTitleException.class, () -> Track.createDraft(title + "🎵"));
    }
}
