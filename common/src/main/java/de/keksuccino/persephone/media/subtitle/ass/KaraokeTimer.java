package de.keksuccino.persephone.media.subtitle.ass;

import org.jetbrains.annotations.NotNull;

/**
 * Finds out which segments of a karaoke line are already sung at a certain time. The time of a syllable starts when the one before it ends. A syllable that got split into several segments, for example because it continues in the
 * next line, only uses its time for the first one, all others follow at its end.
 */
final class KaraokeTimer {

    private KaraokeTimer() {
    }

    /**
     * Sets the karaoke fields of all segments for a time, and tells the state when the next syllable changes something. Has to be called after {@link LineLayout#layout}, and again for every new
     * state, also if the layout is still the same.
     *
     * @param eventStart In milliseconds, like the time.
     */
    static void apply(@NotNull LineLayout layout, @NotNull ShapedLine line, @NotNull EventState state, long eventStart, long time) {
        long now = time - eventStart;
        KaraokeType type = KaraokeType.NONE;
        // These overflow like the times of the tags
        int position = 0;
        int nextDelay = 0;
        boolean restarted = false;
        for (int i = 0; i < layout.segmentCount; i++) {
            Segment segment = layout.segments[i];
            TextRun run = getRunAt(line, state, segment.start);
            // Karaoke tags inside of a segment only move the start of the next one
            for (int j = segment.start + 1; j < segment.end; j++) {
                TextRun inner = getRunAt(line, state, j);
                if (inner == null) continue;
                if (inner.karaokeRestarted) {
                    restarted = true;
                    nextDelay = 0;
                }
                nextDelay += inner.karaokeDelay;
            }

            if ((run != null) && (run.karaoke != KaraokeType.NONE)) type = run.karaoke;
            segment.karaoke = type;
            segment.sung = true;
            segment.partlySung = false;
            segment.swapsColors = false;
            if (type == KaraokeType.NONE) continue;
            if ((run != null) && run.karaokeRestarted) position = 0;
            long start = position + ((run != null) ? run.karaokeDelay : 0);
            long end = start + ((run != null) ? run.karaokeDuration : 0);
            position = (restarted ? 0 : (int) end) + nextDelay;
            nextDelay = 0;
            restarted = false;
            if (type != KaraokeType.FILL) end = start;

            segment.sung = now >= end;
            state.changesAt(eventStart + start, time);
            if (now < start) continue;
            state.changesAt(eventStart + end, time);
            if (now >= end) continue;
            state.changesAlways(time);
            double progress = (double) (now - start) / (end - start);
            double rotation = state.runs[line.glyphs[segment.start].run].style.rotationZ % 360.0;
            if ((rotation > 90.0) && (rotation < 270.0)) {
                progress = 1.0 - progress;
                segment.swapsColors = true;
            }
            segment.partlySung = true;
            segment.fillPosition = (int) Math.rint((segment.fillEnd - segment.fillStart) * progress);
        }
    }

    /**
     * @return Null if no run starts at the character.
     */
    private static TextRun getRunAt(@NotNull ShapedLine line, @NotNull EventState state, int index) {
        TextRun run = state.runs[line.glyphs[index].run];
        return (run.start == index) ? run : null;
    }

}
