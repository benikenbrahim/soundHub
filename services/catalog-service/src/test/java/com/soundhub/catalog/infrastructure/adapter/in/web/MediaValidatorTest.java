package com.soundhub.catalog.infrastructure.adapter.in.web;

import com.soundhub.catalog.domain.model.MediaFile.Kind;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class MediaValidatorTest {
    @Test
    void acceptsJpegAndRejectsMismatchedType() throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpg", output);
        var jpeg = new MockMultipartFile("file", "cover.jpg", "image/jpeg", output.toByteArray());
        assertEquals("image/jpeg", MediaValidator.validate(Kind.cover, jpeg));
        reject(Kind.cover, "image/png", output.toByteArray(), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    void rejectsInvalidAudioAndEmptyFiles() {
        reject(Kind.audio, "audio/mpeg", "ID3-not-an-audio-file".getBytes(), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        reject(Kind.audio, "audio/wav", new byte[0], HttpStatus.BAD_REQUEST);
    }

    @Test
    void enforcesSeparateSizeLimits() {
        reject(Kind.cover, "image/png", new byte[5 * 1024 * 1024 + 1], HttpStatus.PAYLOAD_TOO_LARGE);
        reject(Kind.audio, "audio/mpeg", new byte[25 * 1024 * 1024 + 1], HttpStatus.PAYLOAD_TOO_LARGE);
    }

    private void reject(Kind kind, String type, byte[] data, HttpStatus status) {
        var file = new MockMultipartFile("file", "test", type, data);
        var error = assertThrows(ResponseStatusException.class, () -> MediaValidator.validate(kind, file));
        assertEquals(status, error.getStatusCode());
    }
}
