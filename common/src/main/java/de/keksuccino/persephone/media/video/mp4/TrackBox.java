package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.LanguageTags;
import de.keksuccino.persephone.media.video.container.TrackFlag;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A Track Box (trak, ISO/IEC 14496-12, section 8.3.1): everything the header of the file tells about a track. The tables with its samples aren't read here, only their places are remembered.
 */
final class TrackBox {

    private static final int ENABLED_FLAG = 1;
    /** The boxes that matter are never deeper inside of each other. Broken files can have thousands of levels. */
    private static final int MAX_LEVELS = 4;
    private static final int MAX_DESCRIPTIONS = 256;
    private static final int MAX_REFERENCES = 256;
    private static final int MAX_TEXT_SIZE = 1024;
    private static final int MAX_VIDEO_SIZE = 65536;
    /** Track headers have numbers with 16 fractional bits. */
    private static final double FIXED_POINT_ONE = 65536.0;
    /** Track names that only are the names of the program that made the file, or of a part of it. */
    private static final Pattern GENERIC_NAME = Pattern.compile(".*(handle|hdlr|iso media|core media|bento4|gpac|l-smash).*", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    /**
     * The last sample of Vorbis tracks already has the right duration, but some programs also subtract the difference to the length of its packet from the edit list. That's never more than one packet with
     * the usual block sizes.
     */
    private static final long VORBIS_END_TOLERANCE = 25_000_000L;
    private static final String ROLE_SCHEME = "urn:mpeg:dash:role:2011";

    private long number;
    private boolean enabled = true;
    /** Tracks with the same number, except for 0, are alternatives to each other, like subtitles in several languages. */
    private int alternateGroup;
    /** Size the video should get shown with, in pixels with 16 fractional bits. */
    private long shownWidth;
    private long shownHeight;
    @NotNull
    private Placement placement = Placement.NONE;
    private long timeScale;
    /** In ticks of the track, 0 if the file doesn't have it. */
    private long duration;
    private int handler;
    @Nullable
    private String language;
    @Nullable
    private String name;
    @Nullable
    private String handlerName;
    private final Set<TrackFlag> flags = EnumSet.noneOf(TrackFlag.class);
    private final List<SampleDescription> descriptions = new ArrayList<>();
    /** The number of the first sample entry that can get played, or of the first one if there is none. Starts with 1. */
    private int mainDescription = 1;
    /** Numbers of the tracks that contain the chapters of this one. */
    private final List<Long> chapterTracks = new ArrayList<>();
    /** Numbers of the tracks that contain the forced subtitles for this one. */
    private final List<Long> forcedTracks = new ArrayList<>();
    /** If the track only is an addition to another one, like small preview pictures or a mask for transparency. */
    private boolean auxiliary;

    // The places of the boxes that get read later
    @Nullable
    private Place sampleEntries;
    @Nullable
    private Place editList;
    @Nullable
    private Place decodingTimes;
    @Nullable
    private Place timeOffsets;
    @Nullable
    private Place sampleChunks;
    @NotNull
    private SampleSizes.Header sampleSizes = SampleSizes.Header.EMPTY;
    @Nullable
    private Place chunkPositions;
    private boolean largePositions;
    @Nullable
    private Place keyFrames;

    private TrackBox() {
    }

    /**
     * Reads the box that the reader is at.
     */
    @NotNull
    static TrackBox read(@NotNull BoxReader reader) throws IOException {
        TrackBox track = new TrackBox();
        track.readBoxes(reader, reader.getDataPosition(), reader.getDataEnd(), MAX_LEVELS);
        track.readDescriptions(reader);
        for (int i = track.descriptions.size(); i > 0; i--) {
            if (track.descriptions.get(i - 1).getProblem() == null) track.mainDescription = i;
        }
        track.flags.add(track.enabled ? TrackFlag.DEFAULT : TrackFlag.DISABLED);
        if (!track.descriptions.isEmpty() && track.getDescription().isForced()) track.flags.add(TrackFlag.FORCED);
        return track;
    }

    /**
     * The boxes inside of each other don't need separate methods, because all their types are different.
     *
     * @param levels How many levels of boxes get read.
     */
    private void readBoxes(BoxReader reader, long position, long end, int levels) throws IOException {
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            switch (reader.getType()) {
                case BoxTypes.MDIA, BoxTypes.MINF, BoxTypes.STBL, BoxTypes.EDTS, BoxTypes.UDTA -> {
                    if (levels > 1) this.readBoxes(reader, reader.getDataPosition(), next, levels - 1);
                }
                case BoxTypes.TKHD -> this.readHeader(reader);
                case BoxTypes.TREF -> this.readReferences(reader, reader.getDataPosition(), next);
                case BoxTypes.MDHD -> this.readMediaHeader(reader);
                case BoxTypes.HDLR -> this.readHandler(reader);
                case BoxTypes.ELNG -> this.language = LanguageTags.normalize(readText(reader, 4).trim());
                case BoxTypes.NAME -> this.name = readText(reader, 0).trim();
                case BoxTypes.KIND -> this.readKind(readText(reader, 4));
                case BoxTypes.TAGC -> this.readCharacteristic(readText(reader, 0));
                case BoxTypes.STSD -> this.sampleEntries = Place.of(reader);
                case BoxTypes.ELST -> this.editList = Place.of(reader);
                case BoxTypes.STTS -> this.decodingTimes = Place.of(reader);
                case BoxTypes.CTTS -> this.timeOffsets = Place.of(reader);
                case BoxTypes.STSC -> this.sampleChunks = Place.of(reader);
                case BoxTypes.STSZ, BoxTypes.STZ2 -> this.sampleSizes = SampleSizes.Header.read(reader);
                case BoxTypes.STCO, BoxTypes.CO64 -> {
                    this.chunkPositions = Place.of(reader);
                    this.largePositions = reader.getType() == BoxTypes.CO64;
                }
                case BoxTypes.STSS -> this.keyFrames = Place.of(reader);
                default -> {
                }
            }
        }
    }

    /**
     * Section 8.3.2.
     */
    private void readHeader(BoxReader reader) throws IOException {
        if (!reader.loadData(84)) return;
        this.enabled = (reader.getInt(0) & ENABLED_FLAG) != 0;
        boolean large = reader.getByte(0) == 1;
        this.number = reader.getUnsignedInt(large ? 20 : 12);
        int sizes = large ? 88 : 76;
        if (!reader.loadData(sizes + 8)) return;
        this.alternateGroup = reader.getShort(large ? 46 : 34);
        this.shownWidth = reader.getUnsignedInt(sizes);
        this.shownHeight = reader.getUnsignedInt(sizes + 4);
        this.placement = Placement.read(reader, large ? 52 : 40, this.shownWidth / FIXED_POINT_ONE, this.shownHeight / FIXED_POINT_ONE);
    }

    /**
     * Section 8.4.2.
     */
    private void readMediaHeader(BoxReader reader) throws IOException {
        if (!reader.loadData(24)) return;
        boolean large = reader.getByte(0) == 1;
        if (large && !reader.loadData(36)) return;
        this.timeScale = reader.getUnsignedInt(large ? 20 : 12);
        long duration = large ? reader.getLong(24) : reader.getUnsignedInt(16);
        // All bits are set if the duration is unknown
        this.duration = (duration < 0 || (!large && duration == 0xFFFFFFFFL)) ? 0 : duration;
        // The box with a complete language tag counts more
        if (this.language != null) return;
        int code = reader.getShort(large ? 32 : 20);
        if (code < MacintoshLanguages.END) {
            this.language = MacintoshLanguages.toTag(code);
            return;
        }
        // Three letters with 5 bits each
        StringBuilder letters = new StringBuilder(3);
        for (int shift = 10; shift >= 0; shift -= 5) letters.append((char) (0x60 + ((code >> shift) & 0x1F)));
        this.language = LanguageTags.normalize(letters.toString());
    }

    /**
     * Section 8.4.3. QuickTime files can have a second one for the data, which comes later.
     */
    private void readHandler(BoxReader reader) throws IOException {
        if (this.handler != 0 || !reader.loadData(12)) return;
        this.handler = reader.getInt(8);
        String name = readText(reader, 24);
        // In QuickTime files, the length of the name comes first
        if (!name.isEmpty() && name.charAt(0) < ' ') name = name.substring(1);
        this.handlerName = GENERIC_NAME.matcher(name).matches() ? null : name.trim();
    }

    /**
     * Section 8.10.4: what the track is for.
     *
     * @param kind Two texts behind each other. The first one tells where the meaning of the second one is defined.
     */
    private void readKind(String kind) {
        int separator = kind.indexOf('\0');
        if (separator < 0 || !kind.substring(0, separator).equals(ROLE_SCHEME)) return;
        TrackFlag flag = switch (kind.substring(separator + 1)) {
            case "commentary" -> TrackFlag.COMMENTARY;
            case "forced-subtitle" -> TrackFlag.FORCED;
            case "caption", "easyreader", "enhanced-audio-intelligibility" -> TrackFlag.HEARING_IMPAIRED;
            case "description" -> TrackFlag.VISUAL_IMPAIRED;
            default -> null;
        };
        if (flag != null) this.flags.add(flag);
    }

    /**
     * Files for devices of Apple tell the same with tags (QuickTime File Format, media characteristic tags).
     */
    private void readCharacteristic(String characteristic) {
        switch (characteristic) {
            case "public.accessibility.transcribes-spoken-dialog", "public.accessibility.describes-music-and-sound", "public.easy-to-read" -> this.flags.add(TrackFlag.HEARING_IMPAIRED);
            case "public.accessibility.describes-video" -> this.flags.add(TrackFlag.VISUAL_IMPAIRED);
            default -> {
            }
        }
    }

    /**
     * Section 8.3.3.
     */
    private void readReferences(BoxReader reader, long position, long end) throws IOException {
        for (long child = position; reader.readChild(child, end); child = reader.getDataEnd()) {
            switch (reader.getType()) {
                case BoxTypes.CHAP -> readNumbers(reader, this.chapterTracks);
                case BoxTypes.FORC -> readNumbers(reader, this.forcedTracks);
                case BoxTypes.THMB, BoxTypes.AUXL -> this.auxiliary = true;
                default -> {
                }
            }
        }
    }

    private static void readNumbers(BoxReader reader, List<Long> target) throws IOException {
        Table numbers = new Table(reader, reader.getDataPosition(), reader.getDataEnd(), 4, MAX_REFERENCES);
        for (int i = 0; i < numbers.size(); i++) target.add(numbers.getInt(i, 0) & 0xFFFFFFFFL);
    }

    /**
     * The sample entries look different for every type of track, and the box that tells the type can be behind them.
     */
    private void readDescriptions(BoxReader reader) throws IOException {
        TrackType type = this.getType();
        if (type == null || this.sampleEntries == null) return;
        long next;
        for (long child = this.sampleEntries.position(); this.descriptions.size() < MAX_DESCRIPTIONS && reader.readChild(child, this.sampleEntries.end()); child = next) {
            next = reader.getDataEnd();
            this.descriptions.add(SampleDescription.read(reader, type, this.sampleEntries.large(), this.timeScale));
        }
    }

    /**
     * Reads the text at the end of the current box, without the zeros behind it.
     *
     * @param offset Where it starts in the content of the box.
     */
    private static String readText(BoxReader reader, int offset) throws IOException {
        int size = (int) Math.min(MAX_TEXT_SIZE, reader.getDataSize() - offset);
        byte[] text = (size > 0) ? reader.readBytes(reader.getDataPosition() + offset, size) : null;
        if (text == null) return "";
        while (size > 0 && text[size - 1] == 0) size--;
        return new String(text, 0, size, StandardCharsets.UTF_8);
    }

    /**
     * Returns NULL for tracks that are no video, audio or subtitles.
     */
    @Nullable
    TrackType getType() {
        return switch (this.handler) {
            case BoxTypes.VIDE -> TrackType.VIDEO;
            case BoxTypes.SOUN -> TrackType.AUDIO;
            case BoxTypes.SUBT, BoxTypes.SBTL, BoxTypes.TEXT, BoxTypes.SUBP, BoxTypes.CLCP -> TrackType.SUBTITLES;
            default -> null;
        };
    }

    boolean isAuxiliary() {
        return this.auxiliary;
    }

    @NotNull
    List<Long> getChapterTracks() {
        return this.chapterTracks;
    }

    /**
     * Numbers of the tracks that contain nothing but the forced subtitles for this one (QuickTime File Format, referencing a related forced subtitle track).
     */
    @NotNull
    List<Long> getForcedTracks() {
        return this.forcedTracks;
    }

    /**
     * Tracks with the same number are alternatives to each other. 0 if there are none.
     */
    int getAlternateGroup() {
        return this.alternateGroup;
    }

    /**
     * Adds what only the other tracks of the file know.
     *
     * @param hasAlternatives If another track has the same {@link #getAlternateGroup()}. Only the one that gets played by default is enabled then, which doesn't mean that nobody should play the
     * others.
     * @param forced If it's one of the {@link #getForcedTracks()} of another one.
     */
    void setRelations(boolean hasAlternatives, boolean forced) {
        if (hasAlternatives) this.flags.remove(TrackFlag.DISABLED);
        if (forced) this.flags.add(TrackFlag.FORCED);
    }

    @Nullable
    private VideoFormatException getProblem() {
        if (this.descriptions.isEmpty()) return new VideoFormatException(Problem.BROKEN_DATA, "track without a codec");
        VideoFormatException problem = this.getDescription().getProblem();
        if (problem != null) return problem;
        return (this.timeScale == 0) ? new VideoFormatException(Problem.BROKEN_DATA, "track without a time scale") : null;
    }

    /**
     * Only for tracks that have a type.
     */
    @NotNull
    TrackInfo toTrackInfo() {
        String name = (this.name != null && !this.name.isEmpty()) ? this.name : this.handlerName;
        String codecName = this.descriptions.isEmpty() ? "?" : this.getDescription().getCodecName();
        return new TrackInfo(this.number, this.getType(), codecName, this.language, (name == null || name.isEmpty()) ? null : name, Set.copyOf(this.flags), this.getProblem());
    }

    long getNumber() {
        return this.number;
    }

    /**
     * Ticks per second for all times of the track.
     */
    long getTimeScale() {
        return this.timeScale;
    }

    /**
     * Where the last sample ends, in ticks of the track. Samples in movie fragments aren't part of it. 0 if the file doesn't tell it.
     */
    long getDuration() {
        return this.duration;
    }

    /**
     * The sample entry that decides how the track gets played. Only for tracks without a problem.
     */
    @NotNull
    SampleDescription getDescription() {
        return this.descriptions.get(this.mainDescription - 1);
    }

    /**
     * All sample entries. The samples count them from 1 on.
     */
    @NotNull
    List<SampleDescription> getDescriptions() {
        return this.descriptions;
    }

    /**
     * Where the picture or the text of the track is.
     */
    @NotNull
    Placement getPlacement() {
        return this.placement;
    }

    /**
     * How many bytes of a PCM track belong to the same moment, or 0 for all other tracks.
     */
    int getPcmFrameSize() {
        AudioSetup audio = this.descriptions.isEmpty() ? null : this.getDescription().getAudio();
        return (audio != null) ? audio.getPcmFrameSize() : 0;
    }

    /**
     * If samples with this entry can get played.
     *
     * @param number Number of the sample entry, starting with 1.
     */
    boolean isPlayable(int number) {
        if (number == this.mainDescription) return true;
        return number > 0 && number <= this.descriptions.size() && this.descriptions.get(number - 1).isCompatible(this.getDescription());
    }

    /**
     * Width the video should get shown with if it keeps its height, in pixels.
     */
    int getDisplayWidth() {
        SampleDescription description = this.getDescription();
        double width = description.getWidth();
        if (description.getPixelWidth() != description.getPixelHeight()) {
            width = width * description.getPixelWidth() / description.getPixelHeight();
        } else if (this.shownWidth > 0 && this.shownHeight > 0) {
            width = (double) description.getHeight() * this.shownWidth / this.shownHeight;
        }
        return (int) Math.max(Math.min(1, description.getWidth()), Math.min(MAX_VIDEO_SIZE, Math.round(width)));
    }

    /**
     * Creates the table with the samples that the header of the file describes.
     */
    @NotNull
    SampleTable createSampleTable(@NotNull BoxReader reader) {
        DecodingTimes times = new DecodingTimes(createTable(reader, this.decodingTimes, DecodingTimes.ENTRY_SIZE));
        TimeOffsets offsets = new TimeOffsets(createTable(reader, this.timeOffsets, TimeOffsets.ENTRY_SIZE));
        SampleChunks chunks = new SampleChunks(createTable(reader, this.sampleChunks, SampleChunks.ENTRY_SIZE));
        Table positions = createTable(reader, this.chunkPositions, this.largePositions ? 8 : 4);
        // Audio decoders can start at every packet. An empty list would mean that a video has no key frames at all, which is never true, so it's the same as a missing one.
        boolean hasKeyFrames = this.getType() == TrackType.VIDEO && this.keyFrames != null && this.keyFrames.count() > 0;
        Table keyFrames = hasKeyFrames ? createTable(reader, this.keyFrames, 4) : null;
        return new SampleTable(new SampleSizes(reader, this.sampleSizes.withMinSize(this.getPcmFrameSize())), times, offsets, chunks, positions, this.largePositions, keyFrames);
    }

    private static Table createTable(BoxReader reader, @Nullable Place place, int entrySize) {
        return (place == null) ? new Table(reader) : new Table(reader, place.position(), place.end(), entrySize, place.count());
    }

    /**
     * Reads the edit list.
     *
     * @param movieTimeScale Ticks per second of the movie.
     * @param mediaEnd See {@link EditList#read}.
     * @return NULL if the track has none.
     */
    @Nullable
    EditList readEditList(@NotNull BoxReader reader, long movieTimeScale, long mediaEnd) throws IOException {
        if (this.editList == null) return null;
        Table edits = createTable(reader, this.editList, this.editList.large() ? EditList.LARGE_ENTRY_SIZE : EditList.ENTRY_SIZE);
        AudioSetup audio = this.getDescription().getAudio();
        long endTolerance = (audio != null && audio.getCodec() == AudioCodec.VORBIS) ? VORBIS_END_TOLERANCE : 0;
        EditList list = EditList.read(edits, movieTimeScale, this.timeScale, mediaEnd, endTolerance);
        return list.isEmpty() ? null : list;
    }

    /**
     * Where a table is.
     *
     * @param position Where the first entry starts.
     * @param end End of the box.
     * @param count How many entries the file claims to have.
     * @param large If the box has version 1. Edit lists have larger entries then, and it also changes the meaning of some sample entries.
     */
    private record Place(long position, long end, long count, boolean large) {

        private static final int HEADER_SIZE = 8;

        /**
         * Reads the start of the box that the reader is at. All tables begin with the version and flags of the box and the number of entries.
         */
        @Nullable
        static Place of(BoxReader reader) throws IOException {
            if (!reader.loadData(HEADER_SIZE)) return null;
            return new Place(reader.getDataPosition() + HEADER_SIZE, reader.getDataEnd(), reader.getUnsignedInt(4), reader.getByte(0) == 1);
        }

    }

    /**
     * Where the track header puts the track on the imaginary canvas that all tracks share.
     *
     * @param scaleX How many units of the canvas one unit of the track is wide. Always greater than 0.
     * @param width Width in units of the track. Often 0, because only video tracks need it.
     */
    record Placement(double x, double y, double scaleX, double scaleY, double width, double height) {

        static final Placement NONE = new Placement(0, 0, 1, 1, 0, 0);

        /**
         * Reads the matrix, which has the order {a, b, u, c, d, v, x, y, w}. Rotated tracks can't get shown like that, so they stay where they are without the matrix.
         *
         * @param offset Where the matrix is in the loaded fields.
         */
        static Placement read(BoxReader reader, int offset, double width, double height) {
            boolean rotated = reader.getInt(offset) <= 0 || reader.getInt(offset + 4) != 0 || reader.getInt(offset + 12) != 0 || reader.getInt(offset + 16) <= 0;
            if (rotated) return new Placement(0, 0, 1, 1, width, height);
            return new Placement(reader.getInt(offset + 24) / FIXED_POINT_ONE, reader.getInt(offset + 28) / FIXED_POINT_ONE, reader.getInt(offset) / FIXED_POINT_ONE, reader.getInt(offset + 16) / FIXED_POINT_ONE, width, height);
        }

    }

}
