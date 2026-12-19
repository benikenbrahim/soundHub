package com.soundhub.catalog.infrastructure.adapter.in.web;

import com.soundhub.catalog.domain.model.MediaFile.Kind;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.AudioFileFormat;
import java.io.BufferedInputStream;
import java.io.InputStream;

final class MediaValidator {
    private MediaValidator() {}

    static String validate(Kind kind, MultipartFile file) {
        long limit = (kind == Kind.audio ? 25L : 5L) * 1024 * 1024;
        if (file.getSize() > limit) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        }
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String type = file.getContentType();
        try (var data = new BufferedInputStream(file.getInputStream())) {
            if (kind == Kind.cover && validImage(data, type)) {
                return type;
            }
            if (kind == Kind.audio) {
                if ("audio/mpeg".equals(type) && validMp3(data)) {
                    return type;
                }
                if ("audio/wav".equals(type) || "audio/x-wav".equals(type)) {
                    var format = AudioSystem.getAudioFileFormat(data);
                    long bytes = (long) format.getFrameLength() * format.getFormat().getFrameSize();
                    if (AudioFileFormat.Type.WAVE.equals(format.getType()) && bytes > 0 && bytes <= file.getSize() - 44) {
                        return "audio/wav";
                    }
                }
            }
        } catch (Exception invalid) {
            // Decoders may reject malformed data even when the declared type looks valid.
        }
        throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    private static boolean validImage(InputStream data, String type) throws Exception {
        if (!"image/jpeg".equals(type) && !"image/png".equals(type)) {
            return false;
        }
        try (var input = new MemoryCacheImageInputStream(data)) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return false;
            var reader = readers.next();
            try {
                reader.setInput(input);
                return type.equalsIgnoreCase("image/" + reader.getFormatName())
                        && (long) reader.getWidth(0) * reader.getHeight(0) <= 12_000_000
                        && reader.read(0) != null;
            } finally {
                reader.dispose();
            }
        }
    }

    private static boolean validMp3(InputStream data) throws Exception {
        // Bound the ID3 tag before JLayer allocates a buffer for it.
        data.mark(10);
        byte[] head = data.readNBytes(10);
        data.reset();
        if (head.length < 10) return false;
        if (head[0] == 'I' && head[1] == 'D' && head[2] == '3') {
            if (head[6] != 0 || head[7] < 0 || head[8] < 0 || head[9] < 0) return false;
        } else if ((head[0] & 255) != 255 || (head[1] & 224) != 224) {
            return false;
        }
        var stream = new Bitstream(data);
        var frame = stream.readFrame();
        return frame != null && frame.layer() == 3 && new Decoder().decodeFrame(frame, stream) != null;
    }
}
