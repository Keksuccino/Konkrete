package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * All fonts that a subtitle track can use: the ones that come with the video or the script, the ones of the system, and the ones of Persephone for everything else. Only used by one thread at a time.
 */
@ApiStatus.Internal
public final class SubtitleFonts {

    /** From this difference on, a font isn't bold enough for a request. */
    private static final int FAKE_BOLD_DIFFERENCE = 150;

    /** NULL without fonts of the system. */
    @Nullable
    private final Supplier<SystemFonts> systemFonts;
    private final List<FontSource> newSources = new ArrayList<>();
    private final List<OpenTypeFont> ownFonts = new ArrayList<>();
    /**
     * For every font of the {@link SystemFonts} that this track uses, the copy that gets used instead. The index of the system fonts stays in the memory until the game exits, so everything that its
     * own objects load would never get freed. There is only one copy per font, so the same font also is the same {@link SelectedFont}.
     */
    private final Map<OpenTypeFont, OpenTypeFont> systemCopies = new IdentityHashMap<>();
    private final Map<Request, FontSelection> selections = new HashMap<>();
    /** Makes sure that there is only one object for the same font. */
    private final Map<SelectedFont, SelectedFont> selectedFonts = new HashMap<>();
    @Nullable
    private String language;

    /**
     * @param useSystemFonts False makes the result the same on every computer.
     */
    public SubtitleFonts(boolean useSystemFonts) {
        this(useSystemFonts ? SystemFonts::get : null);
    }

    SubtitleFonts(@Nullable Supplier<SystemFonts> systemFonts) {
        this.systemFonts = systemFonts;
    }

    /**
     * Adds a file with one or more fonts that came with the video or the script. If several fonts fit equally well, the first one wins. Nothing gets read before the first {@link #select(String, int, boolean)}.
     * Existing {@link FontSelection}s don't change, so get new ones after adding fonts later.
     */
    public void add(@NotNull FontSource source) {
        this.newSources.add(source);
        this.selections.clear();
    }

    /**
     * Language of the text, which decides about the look of Chinese characters in fonts that aren't from the video. Has to be set before the first {@link #select(String, int, boolean)}, because
     * characters that already have a font keep it. If the language changes later, the text gets a mix of both looks.
     *
     * @param language Code like "ja", "jpn", "zh-Hant" or "zh-TW". NULL if it's unknown, then the Japanese look comes first.
     */
    public void setLanguage(@Nullable String language) {
        this.language = language;
    }

    /**
     * Finds the font for a text. There always is a result. It looks for the name in the fonts of the video and the script first, then in the fonts of the system. After that come other fonts with the
     * same sizes ({@link FontAliases}), and the fonts of Persephone.<br><br>
     *
     * The first request for a font that didn't come with the video can take a few seconds, because the names of all fonts of the computer have to be read for it. So never call this in the render
     * thread of the game.
     *
     * @param name Name of the family, full name or PostScript name, as it stands in the script. An "@" at the start means vertical text.
     * @param weight 400 is normal, 700 is bold. The values 0, 1 and -1 of ASS have to be converted before.
     */
    @NotNull
    public FontSelection select(@NotNull String name, int weight, boolean italic) {
        Request request = new Request(name, weight, italic);
        FontSelection selection = this.selections.get(request);
        if (selection == null) {
            selection = this.search(name, weight, italic);
            this.selections.put(request, selection);
        }
        return selection;
    }

    @NotNull
    private FontSelection search(@NotNull String name, int weight, boolean italic) {
        for (FontSource source : this.newSources) this.ownFonts.addAll(OpenTypeFont.readAll(source));
        this.newSources.clear();
        boolean vertical = name.startsWith("@");
        String family = vertical ? name.substring(1) : name;
        List<OpenTypeFont> fonts = findFamily(this.ownFonts, family, weight, italic);
        if (fonts.isEmpty() && this.systemFonts != null && !family.isEmpty() && !BundledFonts.isDefault(family)) {
            List<OpenTypeFont> systemFonts = this.systemFonts.get().getFonts();
            fonts = findFamily(systemFonts, family, weight, italic);
            if (fonts.isEmpty()) fonts = sortByStyle(systemFonts.stream().filter(font -> containsName(font.getNames().otherFamilies(), family)), weight, italic);
            for (String alias : fonts.isEmpty() ? FontAliases.find(family) : List.<String>of()) {
                fonts = findFamily(systemFonts, alias, weight, italic);
                if (!fonts.isEmpty()) break;
            }
            fonts = fonts.stream().map(this::copy).toList();
        }
        if (fonts.isEmpty()) fonts = List.of(BundledFonts.get(family));
        return new FontSelection(this, fonts.stream().map(font -> this.prepare(font, weight, italic)).toList(), weight, italic, vertical);
    }

    @NotNull
    private OpenTypeFont copy(@NotNull OpenTypeFont systemFont) {
        return this.systemCopies.computeIfAbsent(systemFont, OpenTypeFont::new);
    }

    /**
     * Finds all fonts with a name, the best one for the weight and italic first.
     */
    @NotNull
    private static List<OpenTypeFont> findFamily(@NotNull List<OpenTypeFont> fonts, @NotNull String name, int weight, boolean italic) {
        List<Candidate> candidates = new ArrayList<>();
        for (OpenTypeFont font : fonts) {
            // The name of a single font is an exact request, but every font of a family has to compete with the others
            if (containsName(font.getNames().families(), name)) candidates.add(new Candidate(font, getDistance(font, weight, italic)));
            else if (isFontName(font, name)) candidates.add(new Candidate(font, 0));
        }
        // Sorting keeps the order of equally good ones
        candidates.sort(Comparator.comparingInt(Candidate::distance));
        return candidates.stream().map(Candidate::font).toList();
    }

    /**
     * Sorts the fonts of a family, the best one for the weight and italic first.
     */
    @NotNull
    private static List<OpenTypeFont> sortByStyle(@NotNull Stream<OpenTypeFont> family, int weight, boolean italic) {
        return family.sorted(Comparator.comparingInt(font -> getDistance(font, weight, italic))).toList();
    }

    private static boolean containsName(@NotNull List<String> names, @NotNull String name) {
        for (String other : names) {
            if (other.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    /**
     * If a name stands for this single font, not for its family. TrueType fonts only count with their full name, like "Arial Bold", and fonts with PostScript outlines only with their PostScript name,
     * like "MyriadPro-Bold". That's how Windows finds them, and scripts rely on it. A name that is both always counts.
     */
    private static boolean isFontName(@NotNull OpenTypeFont font, @NotNull String name) {
        boolean fullName = containsName(font.getNames().fullNames(), name);
        boolean postScriptName = name.equalsIgnoreCase(font.getNames().postScriptName());
        return (fullName == postScriptName) ? fullName : font.isPostScript() ? postScriptName : fullName;
    }

    /**
     * How far away a font is from a request. 0 is an exact match, and smaller is better. The numbers are the ones of libass, which many players use for ASS files. Don't change them, otherwise scripts
     * get another font of a family here than in these players.
     */
    private static int getDistance(@NotNull OpenTypeFont font, int weight, boolean italic) {
        int distance = 0;
        if (italic && !font.isItalic()) distance = 1;
        else if (!italic && font.isItalic()) distance = 4;
        int fontWeight = font.getWeight();
        // Such a font gets fake bold, so it's closer to the request than its weight
        if (isFakeBold(font, weight)) fontWeight += 120;
        return distance + 73 * Math.abs(fontWeight - weight) / 256;
    }

    private static boolean isFakeBold(@NotNull OpenTypeFont font, int weight) {
        return !font.isBold() && weight > font.getWeight() + FAKE_BOLD_DIFFERENCE;
    }

    /**
     * Decides if bold and italic have to be faked, because the font itself is too light or not italic. The same font with the same fakes always gives the same object, so comparing them with
     * <code>==</code> is enough. That only works if nobody else creates a {@link SelectedFont}.
     */
    @NotNull
    SelectedFont prepare(@NotNull OpenTypeFont font, int weight, boolean italic) {
        SelectedFont selected = new SelectedFont(font, isFakeBold(font, weight), italic && !font.isItalic());
        SelectedFont existing = this.selectedFonts.putIfAbsent(selected, selected);
        return (existing == null) ? selected : existing;
    }

    /**
     * Finds a font for a character that isn't in the requested one.
     *
     * @return NULL if there is none.
     */
    @Nullable
    SelectedFont findFallback(int codepoint, int weight, boolean italic) {
        OpenTypeFont font = BundledFonts.find(codepoint, this.language);
        if (font != null) return this.prepare(font, weight, italic);
        // Checked here too, because nobody should wait for the index because of a character that can't be in any font
        if (this.systemFonts == null || !SystemFonts.isSearchable(codepoint)) return null;
        SystemFonts systemFonts = this.systemFonts.get();
        OpenTypeFont normal = systemFonts.findFallback(codepoint);
        if (normal == null) return null;
        // The bold and italic fonts of the same family are better than faking it
        String family = normal.getNames().families().get(0);
        for (OpenTypeFont member : sortByStyle(systemFonts.getFonts().stream().filter(other -> containsName(other.getNames().families(), family)), weight, italic)) {
            OpenTypeFont copy = this.copy(member);
            if (copy.getGlyph(codepoint) != 0) return this.prepare(copy, weight, italic);
        }
        return null;
    }

    private record Request(@NotNull String name, int weight, boolean italic) {
    }

    private record Candidate(@NotNull OpenTypeFont font, int distance) {
    }

}
