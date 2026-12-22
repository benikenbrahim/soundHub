package com.soundhub.catalog.infrastructure.adapter.out.storage;

import com.soundhub.catalog.application.port.out.AudioPreview;
import javazoom.jl.decoder.*;
import org.springframework.stereotype.Component;

import javax.sound.sampled.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

@Component
public class WavPreview implements AudioPreview {
    private static final int SECONDS = 30;

    // Re-encode decoded samples only. Never forward source metadata or trailing audio.
    @Override
    public byte[] firstThirtySeconds(String contentType, InputStream source) throws IOException {
        try (var input = new BufferedInputStream(source)) {
            if ("audio/mpeg".equals(contentType)) return mp3(input);
            try (var wav = AudioSystem.getAudioInputStream(input)) {
                AudioFormat format = wav.getFormat();
                if (format.getChannels() < 1 || format.getChannels() > 2
                        || !(format.getSampleRate() > 0 && format.getSampleRate() <= 192000)) {
                    throw new IOException("Unsupported preview format");
                }
                var pcm = new AudioFormat(format.getSampleRate(), 16, format.getChannels(), true, false);
                try (var decoded = AudioSystem.getAudioInputStream(pcm, wav)) {
                    int limit = (int) pcm.getSampleRate() * SECONDS * pcm.getFrameSize();
                    byte[] samples = decoded.readNBytes(limit);
                    return wave(pcm, samples, samples.length);
                }
            }
        } catch (UnsupportedAudioFileException | JavaLayerException | RuntimeException e) {
            throw new IOException("Cannot decode preview", e);
        }
    }

    private byte[] mp3(InputStream input) throws JavaLayerException, IOException {
        var stream = new Bitstream(input);
        var decoder = new Decoder();
        ByteBuffer samples = null;
        AudioFormat format = null;
        Header header;
        while ((header = stream.readFrame()) != null) {
            var frame = (SampleBuffer) decoder.decodeFrame(header, stream);
            if (samples == null) {
                format = new AudioFormat(frame.getSampleFrequency(), 16, frame.getChannelCount(), true, false);
                int limit = frame.getSampleFrequency() * SECONDS * format.getFrameSize();
                samples = ByteBuffer.allocate(limit).order(ByteOrder.LITTLE_ENDIAN);
            }
            for (int i = 0; i < frame.getBufferLength() && samples.hasRemaining(); i++) {
                samples.putShort(frame.getBuffer()[i]);
            }
            stream.closeFrame();
            if (!samples.hasRemaining()) break;
        }
        if (samples == null) throw new IOException("Missing audio frames");
        return wave(format, samples.array(), samples.position());
    }

    private byte[] wave(AudioFormat format, byte[] samples, int length) throws IOException {
        if (length == 0) throw new IOException("Empty audio");
        var output = new ByteArrayOutputStream(length + 44);
        var frames = new AudioInputStream(new ByteArrayInputStream(samples, 0, length),
                format, length / format.getFrameSize());
        AudioSystem.write(frames, AudioFileFormat.Type.WAVE, output);
        return output.toByteArray();
    }
}
