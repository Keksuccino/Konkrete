package de.keksuccino.persephone.media.video.container;

/**
 * What a file says about the purpose of a track. A flag that isn't set can also mean that the file doesn't tell it.
 */
public enum TrackFlag {

    /**
     * The track can get played if nobody chooses something else. In many files, all tracks have this flag, and in others none, so it doesn't tell which one is the main track.
     * {@link Demuxer#getAudioTrack()} is the right way to get that.
     */
    DEFAULT,
    /** Subtitles that should get shown even if the user didn't ask for any, because they only translate signs and parts in foreign languages. */
    FORCED,
    /** In the original language of the video. */
    ORIGINAL,
    /** Somebody talks about the video. */
    COMMENTARY,
    /** Made for people who can't hear well. */
    HEARING_IMPAIRED,
    /** Made for people who can't see well, for example sound that also describes the pictures. */
    VISUAL_IMPAIRED,
    /** The track should only get played if somebody chooses it. */
    DISABLED

}
