package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.opus.OpusDecoder;
import de.keksuccino.persephone.media.video.vorbis.VorbisDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the decoder that fits to the sound of a video.
 */
public final class AudioDecoders {

    private AudioDecoders() {
    }

    /**
     * @throws VideoFormatException If the headers of the track are broken or use something that isn't supported, like surround sound.
     */
    @NotNull
    public static AudioDecoder create(@NotNull AudioTrackInfo track) throws VideoFormatException {
        return switch (track.codec()) {
            case VORBIS -> new VorbisDecoder(track.codecPrivate());
            case OPUS -> new OpusDecoder(track.codecPrivate());
        };
    }

}
