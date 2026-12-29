package de.keksuccino.persephone.media.video.player;

/**
 * A time for which subtitles get drawn. Subtitles of signs often move exactly with the picture, so every picture has its own moment. Only while a picture stays on screen for long, there are more of them.
 *
 * @param seek Grows with every seek. Times can only get compared with each other if this is the same.
 * @param time The time on the timeline of the player in microseconds, which goes on over the end of a loop.
 * @param position The same time in the video.
 */
record SubtitleMoment(int seek, long time, long position) {

    /** The time between the moments of the same picture. */
    static final long STEP = 1_000_000L / 30L;
    /** Pictures that stay on screen for at least this long get more moments, because subtitles have to appear in time and animations have to look smooth. */
    private static final long LONG_PICTURE = 2L * STEP;

    /**
     * Returns the last moment of a picture that isn't after the given time.
     */
    static long floor(long pictureTime, long time) {
        long passed = time - pictureTime;
        return (passed < LONG_PICTURE) ? pictureTime : (pictureTime + ((passed / STEP) * STEP));
    }

    /**
     * Returns the moment after another one.
     *
     * @param time A moment.
     * @param pictureTime Time of the picture it belongs to.
     * @param nextPictureTime Time of the picture after that, {@link Long#MAX_VALUE} if there is none.
     */
    static long next(long time, long pictureTime, long nextPictureTime) {
        if (nextPictureTime <= (pictureTime + LONG_PICTURE)) return nextPictureTime;
        return Math.min(Math.max(time + STEP, pictureTime + LONG_PICTURE), nextPictureTime);
    }

    /**
     * If something for this moment has to be visible at the given one already.
     */
    boolean isDue(SubtitleMoment current) {
        return (this.seek == current.seek) && (this.time <= current.time);
    }

}
