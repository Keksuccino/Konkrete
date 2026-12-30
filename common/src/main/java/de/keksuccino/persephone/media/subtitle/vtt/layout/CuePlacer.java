package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.vtt.file.CueSettings;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueSettings.WritingDirection;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Finds a place for new cues that doesn't cover the ones that are visible already (section 7.2 of the WebVTT specification, the steps after the layout). Cues that count lines move line by line until they fit, and disappear if there is no space left.
 * All others move to the nearest free place, and stay where they are if there is none.<br><br>
 *
 * Usage: {@link #begin}, then {@link #add} for everything that is there already, then {@link #place} for the new cues in their order.
 */
public final class CuePlacer {

    /** With more boxes than this, looking for the nearest free place would take too long. No cue moves to another place then. */
    private static final int MAX_SEARCHED_BOXES = 256;

    private int width;
    private int height;
    /** Left, top, right and bottom of everything that is visible. */
    private int[] boxes = new int[4 * 8];
    private int count;
    /** Positions that a cue can move to, and the parts of a row or column that aren't free. */
    private int[] candidates = {};
    private long[] blocked = {};

    /**
     * @param width The size of the area that all cues have to stay in, in pixels.
     */
    public void begin(int width, int height) {
        this.width = width;
        this.height = height;
        this.count = 0;
    }

    /**
     * Adds a rectangle that new cues must not cover.
     */
    public void add(int left, int top, int right, int bottom) {
        if ((left >= right) || (top >= bottom)) return;
        int target = this.count * 4;
        if (target == this.boxes.length) this.boxes = Arrays.copyOf(this.boxes, target * 2);
        this.boxes[target] = left;
        this.boxes[target + 1] = top;
        this.boxes[target + 2] = right;
        this.boxes[target + 3] = bottom;
        this.count++;
    }

    /**
     * Adds a cue that has a place already.
     */
    public void add(@NotNull PlacedCue cue) {
        if (cue.isVisible()) this.add(cue.x, cue.y, cue.x + cue.getBox().getWidth(), cue.y + cue.getBox().getHeight());
    }

    /**
     * Gives a new cue its place, and adds it.
     */
    public void place(@NotNull PlacedCue cue) {
        if (cue.getBox().isEmpty()) return;
        if (cue.getCue().getSettings().snapsToLines()) {
            this.placeByLine(cue);
        } else {
            this.placeByPercentage(cue);
        }
        this.add(cue);
    }

    private void placeByLine(@NotNull PlacedCue cue) {
        CueSettings settings = cue.getCue().getSettings();
        CueBox box = cue.getBox();
        boolean vertical = box.isVertical();
        boolean growsLeft = settings.direction() == WritingDirection.VERTICAL_GROWING_LEFT;
        int step = box.getFirstLineHeight();
        int area = vertical ? this.width : this.height;
        int depth = vertical ? box.getWidth() : box.getHeight();
        if (step == 0) return;
        // An automatic line is the last one. The limit only keeps the numbers small, everything outside of the area is the same
        double number = Double.isNaN(settings.line()) ? -1.0 : Math.max(-area - 1.0, Math.min(settings.line(), area + 1.0));
        int line = (int) Math.floor(number + 0.5);
        if (growsLeft) line = -(line + 1);
        int start = step * line;
        if (growsLeft) start += step - depth;
        if (line < 0) {
            start += area;
            step = -step;
        }
        int position = this.findLine(cue, start, step, area, depth);
        // The other direction, starting at the same place again
        if (position == Integer.MIN_VALUE) position = this.findLine(cue, start, -step, area, depth);
        if (position == Integer.MIN_VALUE) {
            cue.hidden = true;
        } else if (vertical) {
            cue.x = position;
        } else {
            cue.y = position;
        }
    }

    /**
     * Moves a cue line by line until it's inside of the area and covers nothing.
     *
     * @param step How far it moves every time.
     * @return {@link Integer#MIN_VALUE} if there is no such place in this direction.
     */
    private int findLine(@NotNull PlacedCue cue, int position, int step, int area, int depth) {
        CueBox box = cue.getBox();
        boolean vertical = box.isVertical();
        int lineHeight = Math.abs(step);
        // The first line is on the right if the lines grow to the left
        int firstLine = (box.getDirection() == WritingDirection.VERTICAL_GROWING_LEFT) ? (depth - lineHeight) : 0;
        while (true) {
            int obstacle = vertical ? this.findCovered(position, cue.y, box.getWidth(), box.getHeight()) : this.findCovered(cue.x, position, box.getWidth(), box.getHeight());
            boolean inside = (position >= 0) && ((position + depth) <= area);
            if ((obstacle < 0) && inside) return position;
            if ((step < 0) ? ((position + firstLine) < 0) : ((position + firstLine + lineHeight) > area)) return Integer.MIN_VALUE;
            int steps = 1;
            if (obstacle >= 0) {
                // All places before the first one behind the obstacle would cover it too
                int edge = this.boxes[(obstacle * 4) + (vertical ? 0 : 1) + ((step < 0) ? 0 : 2)];
                int distance = (step < 0) ? (position + depth - edge) : (edge - position);
                steps = Math.max(1, (distance + lineHeight - 1) / lineHeight);
            }
            position += step * steps;
        }
    }

    /**
     * @return The number of a box that shares a pixel with a rectangle, or -1.
     */
    private int findCovered(int x, int y, int width, int height) {
        for (int i = 0; i < this.count; i++) {
            int offset = i * 4;
            if ((x < this.boxes[offset + 2]) && ((x + width) > this.boxes[offset]) && (y < this.boxes[offset + 3]) && ((y + height) > this.boxes[offset + 1])) return i;
        }
        return -1;
    }

    private void placeByPercentage(@NotNull PlacedCue cue) {
        CueSettings settings = cue.getCue().getSettings();
        CueBox box = cue.getBox();
        boolean vertical = box.isVertical();
        int position = (int) Math.round((settings.line() * (vertical ? this.width : this.height)) / 100.0);
        int depth = vertical ? box.getWidth() : box.getHeight();
        switch (settings.lineAlign()) {
            case CENTER -> position -= depth / 2;
            case END -> position -= depth;
            default -> {
            }
        }
        if (vertical) {
            cue.x = position;
        } else {
            cue.y = position;
        }
        boolean inside = (cue.x >= 0) && (cue.y >= 0) && ((cue.x + box.getWidth()) <= this.width) && ((cue.y + box.getHeight()) <= this.height);
        if (inside && (this.findCovered(cue.x, cue.y, box.getWidth(), box.getHeight()) < 0)) return;
        if (this.count <= MAX_SEARCHED_BOXES) this.moveToNearestPlace(cue, box.getWidth(), box.getHeight());
    }

    /**
     * Moves a cue to the nearest place where it's inside of the area and covers nothing. If several ones are equally near, it's the highest of them, and then the leftmost one.<br><br>
     *
     * At the nearest place, the cue either has the same X as before, or it touches something at its left or right side. So only these positions have to be tried. For each of them, the boxes in the way block some parts of the column.
     */
    private void moveToNearestPlace(@NotNull PlacedCue cue, int width, int height) {
        int right = this.width - width;
        int bottom = this.height - height;
        if ((right < 0) || (bottom < 0)) return;
        int candidateCount = this.collectColumns(cue.x, width, right);
        long bestDistance = Long.MAX_VALUE;
        int bestX = 0;
        int bestY = 0;
        for (int i = 0; i < candidateCount; i++) {
            int x = this.candidates[i];
            long distanceX = (long) (x - cue.x) * (x - cue.x);
            if (distanceX > bestDistance) continue;
            int y = this.findNearestRow(x, cue.y, width, height, bottom);
            if (y < 0) continue;
            long distance = distanceX + ((long) (y - cue.y) * (y - cue.y));
            if ((distance > bestDistance) || ((distance == bestDistance) && ((y > bestY) || ((y == bestY) && (x >= bestX))))) continue;
            bestDistance = distance;
            bestX = x;
            bestY = y;
        }
        if (bestDistance == Long.MAX_VALUE) return;
        cue.x = bestX;
        cue.y = bestY;
    }

    private int collectColumns(int x, int width, int right) {
        if (this.candidates.length < ((this.count * 2) + 1)) this.candidates = new int[(this.count * 2) + 16];
        int candidateCount = 0;
        this.candidates[candidateCount++] = Math.max(0, Math.min(x, right));
        for (int i = 0; i < this.count; i++) {
            int left = this.boxes[i * 4] - width;
            int behind = this.boxes[(i * 4) + 2];
            if (left >= 0) this.candidates[candidateCount++] = left;
            if (behind <= right) this.candidates[candidateCount++] = behind;
        }
        return candidateCount;
    }

    /**
     * Finds the nearest free Y for a fixed X.
     *
     * @return -1 if the complete column is blocked.
     */
    private int findNearestRow(int x, int y, int width, int height, int bottom) {
        if (this.blocked.length < this.count) this.blocked = new long[this.count + 16];
        int blockedCount = 0;
        for (int i = 0; i < this.count; i++) {
            int offset = i * 4;
            if ((x >= this.boxes[offset + 2]) || ((x + width) <= this.boxes[offset])) continue;
            // The cue can neither start at the first Y nor at any one after it up to the last one
            int first = this.boxes[offset + 1] - height + 1;
            int last = this.boxes[offset + 3] - 1;
            if ((last < 0) || (first > bottom)) continue;
            this.blocked[blockedCount++] = ((long) Math.max(0, first) << 32) | last;
        }
        Arrays.sort(this.blocked, 0, blockedCount);
        int target = Math.max(0, Math.min(y, bottom));
        int best = -1;
        // The free rows are between the end of one part and the start of the next one
        int free = 0;
        for (int i = 0; (i <= blockedCount) && (free <= bottom); i++) {
            int end = (i < blockedCount) ? ((int) (this.blocked[i] >> 32) - 1) : bottom;
            if (end >= free) {
                int nearest = Math.max(free, Math.min(target, Math.min(end, bottom)));
                // The higher one comes first, so it wins if both are equally near
                if ((best < 0) || (Math.abs((long) nearest - y) < Math.abs((long) best - y))) best = nearest;
            }
            if (i < blockedCount) free = Math.max(free, (int) this.blocked[i] + 1);
        }
        return best;
    }

}
