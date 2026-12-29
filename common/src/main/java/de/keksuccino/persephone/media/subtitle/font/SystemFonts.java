package de.keksuccino.persephone.media.subtitle.font;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The index of all fonts of the computer, for finding them by a name or a character. {@link #get()} has the only one of the game, and it stays in the memory until the game exits. Can get used by
 * several threads.<br><br>
 *
 * <b>Only look at the names, the weight and the style of the fonts in this index.</b> Everything else loads parts of the font, like its characters and shapes, and they would stay in the memory until
 * the game exits. Whoever wants to use a font creates a copy with {@link OpenTypeFont#OpenTypeFont(OpenTypeFont)}, whose parts get freed together with the copy.<br><br>
 *
 * The index never changes, so fonts that get installed while the game is running are missing until its next start.
 */
final class SystemFonts {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The first ones to ask for characters that nothing else has. They are complete, normally looking fonts of the different systems: Windows, macOS, then what several systems have. */
    private static final List<String> GOOD_FAMILIES = List.of(
            "segoe ui", "segoe ui symbol", "segoe ui historic", "leelawadee ui", "nirmala ui", "ebrima", "gadugi", "myanmar text", "javanese text", "mongolian baiti", "microsoft himalaya",
            "geeza pro", "arial hebrew", "thonburi", "kohinoor devanagari", "kohinoor bangla", "kohinoor gujarati", "kohinoor telugu", "mukta mahee", "tamil sangam mn", "malayalam sangam mn", "sinhala sangam mn",
            "lao sangam mn", "khmer sangam mn", "kailasa", "kefa", "kefa iii", "apple symbols", "lucida grande",
            "tahoma", "arial", "dejavu sans", "liberation sans", "freesans");
    /** They have nearly everything, but it doesn't look good. */
    private static final List<String> LAST_FAMILIES = List.of("arial unicode ms", "droid sans fallback", "unifont");
    /** Looks like the default font of the subtitles. There is one font for every script. */
    private static final String NOTO_PREFIX = "noto sans";
    /** Ranks of the fonts that aren't in one of the lists. The good ones have smaller numbers. */
    private static final int RANK_NOTO = GOOD_FAMILIES.size();
    private static final int RANK_OTHER = RANK_NOTO + 1;
    private static final int RANK_LAST = RANK_NOTO + 2;
    private static final int NORMAL_WEIGHT = 400;

    private final List<OpenTypeFont> fonts;
    /** The best font for characters that somebody was looking for. NULL values stand for characters that no font has. */
    private final Map<Integer, OpenTypeFont> fallbacks = new HashMap<>();
    /** One font of every family, sorted by how well they fit as a replacement for others. */
    @Nullable
    private List<Candidate> candidates;

    SystemFonts(@NotNull List<Path> folders) {
        // Waiting for the disk takes most of the time, and it's faster when it gets several requests at once. The order of the result is the one of the files
        try (Stream<Path> files = SystemFontFolders.findFiles(folders).parallelStream()) {
            this.fonts = files.flatMap(file -> OpenTypeFont.readAll(FontSource.of(file)).stream()).toList();
        }
    }

    /**
     * The fonts of this computer. The first call reads the names of all of them, which can take a few seconds on a slow hard drive.
     */
    @NotNull
    static SystemFonts get() {
        return Holder.INSTANCE;
    }

    /**
     * All fonts of the computer. They are only for looking at their names, weight and style. To use one, create a copy with {@link OpenTypeFont#OpenTypeFont(OpenTypeFont)}, because everything that
     * these objects load stays in the memory until the game exits.
     */
    @NotNull
    List<OpenTypeFont> getFonts() {
        return this.fonts;
    }

    /**
     * If it makes sense to search all fonts for a character. That's false for characters without a fixed meaning, mostly the symbols that icon fonts have in the areas for private use. The search
     * would take long, and another font would only show a wrong symbol.
     */
    static boolean isSearchable(int codepoint) {
        return switch (Character.getType(codepoint)) {
            case Character.UNASSIGNED, Character.PRIVATE_USE, Character.SURROGATE, Character.CONTROL -> false;
            default -> true;
        };
    }

    /**
     * Finds a font for a character. It's the normal one of its family, neither bold nor italic if possible. Like all fonts of the index, it's only for looking at its names, weight and style, so
     * create a copy with {@link OpenTypeFont#OpenTypeFont(OpenTypeFont)} to use it.
     *
     * @return NULL if there is none.
     */
    @Nullable
    synchronized OpenTypeFont findFallback(int codepoint) {
        if (this.fallbacks.containsKey(codepoint)) return this.fallbacks.get(codepoint);
        OpenTypeFont result = isSearchable(codepoint) ? this.search(codepoint) : null;
        this.fallbacks.put(codepoint, result);
        return result;
    }

    @Nullable
    private OpenTypeFont search(int codepoint) {
        List<Candidate> candidates = this.getCandidates();
        // Reading the characters of all fonts takes long, so only the ones that are made for the character get asked first
        int bit = UnicodeRanges.getBit(codepoint);
        for (Candidate candidate : candidates) {
            boolean listed = candidate.rank < RANK_NOTO || candidate.rank == RANK_LAST;
            if ((listed || bit >= 0 && candidate.font.isMadeFor(bit)) && candidate.has(codepoint)) return candidate.font;
        }
        // Many fonts don't tell what they are made for, and there are no bits for newer parts of Unicode
        candidates.parallelStream().forEach(Candidate::getPages);
        for (Candidate candidate : candidates) {
            if (candidate.has(codepoint)) return candidate.font;
        }
        return null;
    }

    @NotNull
    private List<Candidate> getCandidates() {
        if (this.candidates == null) {
            Comparator<Candidate> order = Comparator.comparingInt(candidate -> candidate.rank);
            order = order.thenComparing(candidate -> candidate.font.isItalic()).thenComparingInt(candidate -> Math.abs(candidate.font.getWeight() - NORMAL_WEIGHT));
            Set<String> families = new HashSet<>();
            // Names with a dot are hidden, for example a font of macOS that has a placeholder for every character
            this.candidates = this.fonts.stream().filter(font -> !font.getNames().families().isEmpty() && !font.getNames().families().get(0).startsWith(".")).map(Candidate::new).sorted(order)
                    .filter(candidate -> families.add(candidate.font.getNames().families().get(0))).toList();
        }
        return this.candidates;
    }

    private static int getRank(@NotNull FontNames names) {
        int rank = RANK_OTHER;
        for (String name : Stream.concat(names.families().stream(), names.otherFamilies().stream()).toList()) {
            String family = name.toLowerCase(Locale.ROOT);
            int index = GOOD_FAMILIES.indexOf(family);
            if (index >= 0) return index;
            if (LAST_FAMILIES.contains(family)) rank = RANK_LAST;
            else if (family.startsWith(NOTO_PREFIX)) rank = RANK_NOTO;
        }
        return rank;
    }

    /** A font that could have characters that others don't have. */
    private static final class Candidate {

        private final OpenTypeFont font;
        private final int rank;
        /** See {@link CharacterMap#getPages()}. NULL as long as nobody needed it. */
        @Nullable
        private BitSet pages;

        private Candidate(@NotNull OpenTypeFont font) {
            this.font = font;
            this.rank = getRank(font.getNames());
        }

        @NotNull
        private BitSet getPages() {
            if (this.pages == null) this.pages = this.readCharacters().getPages();
            return this.pages;
        }

        private boolean has(int codepoint) {
            return this.getPages().get(codepoint >> 8) && this.readCharacters().find(codepoint) != 0;
        }

        @NotNull
        private CharacterMap readCharacters() {
            try {
                return this.font.readCharacters();
            } catch (IOException ex) {
                LOGGER.warn("[PERSEPHONE] Failed to read the characters of the font {}: {}", this.font.getSource().getName(), ex.toString());
                return CharacterMap.EMPTY;
            }
        }

    }

    /** Creates the index at the first use. */
    private static final class Holder {

        private static final SystemFonts INSTANCE = new SystemFonts(SystemFontFolders.find());

    }

}
