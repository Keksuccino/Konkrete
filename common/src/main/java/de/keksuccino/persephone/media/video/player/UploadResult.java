package de.keksuccino.persephone.media.video.player;

/**
 * What a {@link PictureSink} did when it should show the staged picture.
 */
enum UploadResult {

    /** There is no other picture on the screen than before. The staged one stays, so it has to get tried again in the next frame. */
    NOTHING,
    /** There is a new picture on the screen, but it's one that got staged before the latest one. That happens if preparing the pictures takes too long. The latest one has to get tried again in the next frame. */
    OLDER,
    /** The staged picture is on the screen. */
    LATEST

}
