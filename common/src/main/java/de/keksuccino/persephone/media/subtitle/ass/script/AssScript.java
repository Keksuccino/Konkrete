package de.keksuccino.persephone.media.subtitle.ass.script;

import de.keksuccino.persephone.media.subtitle.font.FontSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Everything that a script contains. {@link AssParser} makes it out of a file or a track. Simple formats like SRT use the constructor and {@link #addText(byte[], long, long)}. Only used by one thread
 * at a time.
 */
public final class AssScript {

    private final ScriptInfo info;
    private final StyleTable styles;
    private final AssEvents events;
    private final List<FontSource> fonts;
    /** The format of the events in the packets of a video. */
    private final EventFormat packetFormat;
    private final boolean plainText;
    private final DrawingCache drawings = new DrawingCache();
    @Nullable
    private KnownPackets knownPackets;

    /**
     * Reads a script.
     *
     * @param data UTF-8. The script keeps using it.
     */
    AssScript(byte @NotNull [] data) {
        this.info = new ScriptInfo();
        this.styles = new StyleTable();
        this.events = new AssEvents(this, data);
        ScriptReader reader = new ScriptReader(data, this.info, this.styles, this.events);
        reader.read();
        this.fonts = List.copyOf(reader.getFonts());
        this.packetFormat = EventFormat.forPackets(reader.getEventFormatLine());
        this.plainText = false;
    }

    /**
     * Makes a script without events for subtitles of a simple format. They follow with {@link #addText}.
     *
     * @param style The style of all events.
     * @param width Width of the resolution that the style is made for.
     */
    public AssScript(@NotNull AssStyle style, int width, int height) {
        this.info = new ScriptInfo(width, height);
        this.styles = new StyleTable();
        this.styles.setDefault(style);
        this.events = new AssEvents(this, new byte[0]);
        this.fonts = List.of();
        this.packetFormat = EventFormat.TEXT_ONLY;
        this.plainText = true;
    }

    /**
     * Makes a script without events for subtitles of a simple format whose events can have different places and styles. They follow with {@link #addEvent}.
     *
     * @param styles At least one, all with different names. The first one is the default one and must have the name "Default". A name must not have commas.
     * @param width Width of the resolution that the styles are made for. It should have the aspect ratio of the video, otherwise everything that is next to each other gets stretched or squeezed.
     */
    public AssScript(@NotNull List<AssStyle> styles, int width, int height) {
        this.info = new ScriptInfo(width, height);
        this.styles = new StyleTable();
        this.styles.setDefault(styles.get(0));
        for (AssStyle style : styles.subList(1, styles.size())) this.styles.add(style);
        this.events = new AssEvents(this, new byte[0]);
        this.fonts = List.of();
        this.packetFormat = EventFormat.PLACED_TEXT;
        this.plainText = true;
    }

    /**
     * Adds a packet of a video file, which contains one event. Only for scripts from {@link AssParser#parseHeader(byte[])}, because their head tells which fields the packets have. Does nothing if an
     * event with the same position in the script exists already, or if the data is broken.
     *
     * @param time When the event starts, in milliseconds.
     * @param duration In milliseconds. 0 if it's unknown, then the event ends when the next one starts.
     */
    public void addPacket(byte @NotNull [] data, int offset, int size, long time, long duration) {
        // The packet has the position in the script and the layer first, and then the fields of the script without the layer and the times
        int end = findEnd(data, offset, offset + size);
        FieldReader reader = new FieldReader(data, offset, end);
        if (!reader.next()) return;
        int readOrder = NumberReader.parseInt(data, reader.fieldStart, reader.fieldEnd, 10);
        boolean usable = KnownPackets.isUsable(readOrder);
        if (!reader.next()) return;
        int layer = reader.readInt();
        int start = reader.getPosition();
        EventFormat.Head head = new EventFormat.Head();
        if (!this.packetFormat.readHead(data, start, end, this.styles, head)) return;
        if (!(usable ? this.getKnownPackets().add(readOrder) : this.getKnownPackets().add(time, duration, data, offset, end - offset))) return;
        head.layer = layer;
        this.addEvent(head, readOrder, data, start, end - start, time, duration);
    }

    /**
     * Adds an event that only consists of a text, and is in front of all events that start before it. Only for scripts from the constructor with a style, which all of these events get. In a script
     * from {@link AssParser}, the start of the text would count as the other fields of the event. Does nothing if the same event exists already.
     *
     * @param text UTF-8, with all tags that scripts can have.
     * @param time When the event starts, in milliseconds.
     * @param duration In milliseconds. 0 if it's unknown, then the event ends when the next one starts.
     */
    public void addText(byte @NotNull [] text, long time, long duration) {
        int size = findEnd(text, 0, text.length);
        if (!this.getKnownPackets().add(time, duration, text, 0, size)) return;
        EventFormat.Head head = new EventFormat.Head();
        head.style = this.styles.getDefaultIndex();
        this.addEvent(head, 0, text, 0, size, time, duration);
    }

    /**
     * Adds an event with a style and a place of its own. Only for scripts from the constructor with a list of styles. Does nothing if the same event exists already.<br><br>
     *
     * The margins are relative to the screen, so the event can use the bars around the video. If the text contains a position or a clip, they are relative to the video instead, and still limit how
     * wide the lines can get.
     *
     * @param layer Events of higher layers are in front.
     * @param style Name of one of the styles.
     * @param marginLeft 0 for the margin of the style, like all of the margins.
     * @param marquee Moves the event. NULL if it stays at its place.
     * @param text With all tags that scripts can have.
     * @param time When the event starts, in milliseconds.
     * @param duration In milliseconds. 0 if it's unknown, then the event ends when the next one starts.
     */
    public void addEvent(int layer, @NotNull String style, int marginLeft, int marginRight, int marginVertical, @Nullable AssMarquee marquee, @NotNull String text, long time, long duration) {
        byte[] data = (style + "," + marginLeft + "," + marginRight + "," + marginVertical + "," + ((marquee != null) ? marquee.toField() : "") + "," + text).getBytes(StandardCharsets.UTF_8);
        if (!this.getKnownPackets().add(time, duration, data, 0, data.length)) return;
        EventFormat.Head head = new EventFormat.Head();
        if (!this.packetFormat.readHead(data, 0, data.length, this.styles, head)) return;
        head.layer = layer;
        this.addEvent(head, 0, data, 0, data.length, time, duration);
    }

    /**
     * The text of a packet ends at the first 0, like the strings of C. Some programs write one behind it.
     */
    private static int findEnd(byte[] data, int start, int end) {
        while ((start < end) && (data[start] != 0)) start++;
        return start;
    }

    private void addEvent(EventFormat.Head head, int readOrder, byte[] data, int offset, int size, long time, long duration) {
        head.start = time;
        head.end = time + duration;
        this.events.add(this.packetFormat, head, duration <= 0L, readOrder, data, offset, size);
    }

    /**
     * Gives back the memory that is only useful for adding more events. For scripts that are complete.
     */
    public void trim() {
        this.events.trim();
        this.knownPackets = null;
    }

    private KnownPackets getKnownPackets() {
        if (this.knownPackets == null) this.knownPackets = new KnownPackets();
        return this.knownPackets;
    }

    /**
     * Width of the resolution that all coordinates and sizes are made for. Always greater than 0, also if the script doesn't have it.
     */
    public int getWidth() {
        return this.info.getWidth();
    }

    /**
     * Height of the resolution that all coordinates and sizes are made for. Always greater than 0, also if the script doesn't have it.
     */
    public int getHeight() {
        return this.info.getHeight();
    }

    /**
     * Width of the video that the script got made for ({@code LayoutResX}). It counts instead of the size of the real video, for everything that depends on it.
     *
     * @return 0 if the script doesn't have it. The width and the height are always both 0 or both greater than 0.
     */
    public int getLayoutWidth() {
        return this.info.getLayoutWidth();
    }

    public int getLayoutHeight() {
        return this.info.getLayoutHeight();
    }

    /**
     * If borders and shadows are in units of the script like everything else, and not in pixels of the video.
     */
    public boolean isBorderScaled() {
        return this.info.isBorderScaled();
    }

    /**
     * If the space between two letters depends on the letters.
     */
    public boolean isKerned() {
        return this.info.isKerned();
    }

    /**
     * If the subtitles come from a simple format, so nobody made them for the exact behavior of scripts. Two things should be better than usual for them:
     * <ul>
     *     <li>Long lines can get wrapped at every place that Unicode allows, which is important for languages without spaces.</li>
     *     <li>The resolution of the script has nothing to do with the video, so its aspect ratio is wrong for most of them. Borders, shadows and the space between characters should only use the vertical scale, like the size of the
     *     text.</li>
     * </ul>
     */
    public boolean isPlainText() {
        return this.plainText;
    }

    /**
     * The first two letters of the language, or NULL.
     */
    @Nullable
    public String getLanguage() {
        return this.info.getLanguage();
    }

    @NotNull
    public ColorMatrix getColorMatrix() {
        return this.info.getColorMatrix();
    }

    /**
     * All styles in the order of the script. The first one is always {@link AssStyle#DEFAULT}. Several can have the same name.
     */
    @NotNull
    public List<AssStyle> getStyles() {
        return this.styles.getAll();
    }

    @NotNull
    public AssEvents getEvents() {
        return this.events;
    }

    /**
     * The fonts that are included in the script. They get decoded when somebody reads them the first time.
     */
    @NotNull
    public List<FontSource> getFonts() {
        return this.fonts;
    }

    /**
     * How long lines get wrapped, if the event doesn't tell something else. See {@link AssLine#getWrapStyle()}.
     */
    int getWrapStyle() {
        return this.info.getWrapStyle();
    }

    /**
     * Finds the style for {@code \r}.
     */
    @Nullable
    AssStyle findStyle(byte @NotNull [] data, int start, int end) {
        return this.styles.findExact(data, start, end);
    }

    /**
     * The drawings of all events.
     */
    @NotNull
    DrawingCache getDrawings() {
        return this.drawings;
    }

}
