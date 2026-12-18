package com.soundhub.catalog.domain.model;

import com.soundhub.catalog.domain.exception.InvalidTrackMetadataException;
import com.soundhub.catalog.domain.exception.InvalidTrackTitleException;
import com.soundhub.catalog.domain.exception.TrackStateException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TrackTest {

    private final TrackMetadata metadata = new TrackMetadata(
            "Night Session", "Mia Evans", "Jazz", "Live recording", TrackClassification.PREMIUM);

    @Test
    void createsDraftWithIdAndCreationTime() {
        Track track = Track.createDraft("Night Session");

        assertEquals("Night Session", track.title());
        assertEquals(TrackStatus.DRAFT, track.status());
        assertEquals(TrackClassification.FREE, track.metadata().classification());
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

    @Test
    void editsAndPublishesWithoutChangingIdentityOrCreationTime() {
        Track draft = Track.createDraft("First draft");
        Track published = draft.update(metadata).publish();

        assertEquals(draft.id(), published.id());
        assertEquals(draft.createdAt(), published.createdAt());
        assertEquals(TrackStatus.PUBLISHED, published.status());
        assertEquals(metadata, published.metadata());
        assertEquals(published, published.unpublish().publish());
    }

    @Test
    void rejectsPublishingOrEditingPublishedTracksWithoutArtistAndGenre() {
        Track draft = Track.createDraft(metadata);
        TrackMetadata missingArtist = new TrackMetadata("Song", null, "Jazz", null, null);
        TrackMetadata missingGenre = new TrackMetadata("Song", "Mia", null, null, null);

        assertThrows(TrackStateException.class, () -> draft.update(missingArtist).publish());
        assertThrows(TrackStateException.class, () -> draft.update(missingGenre).publish());
        assertThrows(TrackStateException.class, () -> draft.publish().update(missingGenre));
    }

    @Test
    void rejectsPublishingTwiceAndUnpublishingADraft() {
        Track draft = Track.createDraft(metadata);
        Track published = draft.publish();

        assertThrows(TrackStateException.class, draft::unpublish);
        assertThrows(TrackStateException.class, published::publish);
    }

    @Test
    void archivingADraftOrPublishedTrackIsFinal() {
        Track draft = Track.createDraft(metadata);
        Track archived = draft.publish().archive();

        assertEquals(TrackStatus.ARCHIVED, archived.status());
        assertEquals(draft.archive(), archived);
        assertThrows(TrackStateException.class, archived::publish);
        assertThrows(TrackStateException.class, archived::unpublish);
        assertThrows(TrackStateException.class, archived::archive);
        assertThrows(TrackStateException.class, () -> archived.update(metadata));
    }

    @Test
    void trimsAndValidatesOptionalMetadata() {
        TrackMetadata trimmed = new TrackMetadata("Song", " Mia ", " Jazz ", " Live ", null);
        assertEquals("Mia", trimmed.artist());
        assertEquals("Jazz", trimmed.genre());
        assertEquals("Live", trimmed.description());

        assertThrows(InvalidTrackMetadataException.class,
                () -> new TrackMetadata("Song", "  ", "Jazz", null, null));
        assertThrows(InvalidTrackMetadataException.class,
                () -> new TrackMetadata("Song", "a".repeat(201), null, null, null));
        assertThrows(InvalidTrackMetadataException.class,
                () -> new TrackMetadata("Song", null, "g".repeat(101), null, null));
        assertThrows(InvalidTrackMetadataException.class,
                () -> new TrackMetadata("Song", null, null, "d".repeat(2001), null));
    }
}
