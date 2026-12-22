package com.soundhub.catalog.infrastructure.adapter.in.web;

import com.soundhub.catalog.application.port.in.TrackMedia;
import com.soundhub.catalog.domain.exception.TrackStateException;
import com.soundhub.catalog.domain.model.MediaFile.Kind;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.NoSuchElementException;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tracks/{id}/{kind:audio|cover}")
public class MediaController {
    private final TrackMedia media;

    public MediaController(TrackMedia media) {
        this.media = media;
    }

    @RequestMapping(method = {RequestMethod.PUT, RequestMethod.POST}, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void upload(@PathVariable UUID id, @PathVariable Kind kind, @RequestPart("file") MultipartFile file)
            throws IOException {
        String type = MediaValidator.validate(kind, file);
        try (var data = file.getInputStream()) {
            media.upload(id, kind, type, file.getSize(), data);
        }
    }

    @GetMapping
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID id, @PathVariable Kind kind,
                                                        @RequestHeader("X-SoundHub-Uid") String uid,
                                                        @RequestHeader(value = "Prefer", defaultValue = "") String prefer)
            throws IOException {
        var file = media.download(id, kind, uid, "preview-if-locked".equals(prefer));
        var response = ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate());
        if (file.preview()) response.header("Preference-Applied", "preview-if-locked");
        return response
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(file.contentType())).contentLength(file.size())
                .body(new InputStreamResource(file.data()));
    }

    @ExceptionHandler(SecurityException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    void forbidden() {}

    @ExceptionHandler(NoSuchElementException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    void missing() {}

    @ExceptionHandler(TrackStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    void conflict() {}

    @ExceptionHandler({IOException.class, IllegalStateException.class})
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    void unavailable() {}
}
