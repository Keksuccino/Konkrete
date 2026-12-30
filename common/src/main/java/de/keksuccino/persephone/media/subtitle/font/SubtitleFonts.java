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

    /** The first character of all names from {@link #ofOptions(String)}. It never appears in the name of a real font. */
    private static final char OPTIONS_MARK = '\uFFFF';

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
     * Marks the name of a font that the subtitles themselves don't ask for: the one that the user has chosen, or the default one. The fonts that came with the subtitles must not replace it just because they have the same name, so for such a
     * name they only count if there is no other font with it. The result works everywhere where names of fonts work, also in scripts.
     *
     * @param name Can start with an "@" for vertical text.
     */
    @NotNull
    public static String ofOptions(@NotNull String name) {
        return name.startsWith("@") ? ("@" + OPTIONS_MARK + name.substring(1)) : (OPTIONS_MARK + name);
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
     * Language of the text, which decides about the look of Chinese characters in fonts that aren't from the video. Only counts for the {@link FontSelection}s
     * that somebody asks for after this.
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
        return this.select(List.of(name), weight, italic, this.language);
    }

    /**
     * Finds the font for a text that names several ones, like the style sheets of web pages do it. The first name with a font decides, and characters that it doesn't have come from the other names. Nothing gets read for a name before it's
     * needed.
     *
     * @param names The best one first, at least one. See {@link #select(String, int, boolean)}. Vertical text only works with a single name.
     * @param language See {@link #setLanguage(String)}, which doesn't count here.
     */
    @NotNull
    public FontSelection select(@NotNull List<String> names, int weight, boolean italic, @Nullable String language) {
        Request request = new Request(names, weight, italic, language);
        FontSelection selection = this.selections.get(request);
        if (selection == null) {
            selection = this.search(request);
            this.selections.put(request, selection);
        }
        return selection;
    }

    /**
     * See {@link #setLanguage(String)}.
     */
    @Nullable
    public String getLanguage() {
        return this.language;
    }

    @NotNull
    private FontSelection search(@NotNull Request request) {
        List<String> names = request.names();
        boolean vertical = names.get(0).startsWith("@");
        List<SelectedFont> fonts = List.of();
        int used = 0;
        while (fonts.isEmpty() && (used < names.size())) {
            fonts = this.findFonts(vertical ? names.get(used).substring(1) : names.get(used), request.weight(), request.italic());
            used++;
        }
        if (fonts.isEmpty()) fonts = List.of(this.prepare(BundledFonts.getDefault(), request.weight(), request.italic()));
        return new FontSelection(this, fonts, names.subList(used, names.size()), request.weight(), request.italic(), vertical, request.language());
    }

    /**
     * Finds all fonts for a name, the best one for the weight and italic first.
     *
     * @return Empty if there is no font with this name and nothing with the same sizes.
     */
    @NotNull
    List<SelectedFont> findFonts(@NotNull String family, int weight, boolean italic) {
        boolean fromOptions = !family.isEmpty() && (family.charAt(0) == OPTIONS_MARK);
        String name = fromOptions ? family.substring(1) : family;
        List<OpenTypeFont> fonts = fromOptions ? List.of() : this.findOwnFonts(name, weight, italic);
        if (fonts.isEmpty()) fonts = this.findSystemFonts(name, weight, italic);
        if (fonts.isEmpty() && fromOptions && (BundledFonts.get(name) == null)) fonts = this.findOwnFonts(name, weight, italic);
        for (String alias : fonts.isEmpty() ? FontAliases.find(name) : List.<String>of()) {
            fonts = this.findSystemFamily(alias, weight, italic);
            if (!fonts.isEmpty()) break;
        }
        if (fonts.isEmpty()) {
            OpenTypeFont bundled = BundledFonts.get(name);
            if (bundled != null) fonts = List.of(bundled);
        }
        return fonts.stream().map(font -> this.prepare(font, weight, italic)).toList();
    }

    /**
     * Only looks at the fonts that came with the subtitles. They get opened for this if that didn't happen before.
     */
    @NotNull
    private List<OpenTypeFont> findOwnFonts(@NotNull String name, int weight, boolean italic) {
        for (FontSource source : this.newSources) this.ownFonts.addAll(OpenTypeFont.readAll(source));
        this.newSources.clear();
        return findFamily(this.ownFonts, name, weight, italic);
    }

    /**
     * Looks for the family in the fonts of the computer first, then for other names that fonts have for older programs.
     */
    @NotNull
    private List<OpenTypeFont> findSystemFonts(@NotNull String name, int weight, boolean italic) {
        // The default font always is the one of Persephone, so the fonts of the computer don't have to be read for it
        if ((this.systemFonts == null) || name.isEmpty() || BundledFonts.isDefault(name)) return List.of();
        List<OpenTypeFont> fonts = this.findSystemFamily(name, weight, italic);
        if (!fonts.isEmpty()) return fonts;
        return sortByStyle(this.systemFonts.get().getFonts().stream().filter(font -> containsName(font.getNames().otherFamilies(), name)), weight, italic).stream().map(this::copy).toList();
    }

    @NotNull
    private List<OpenTypeFont> findSystemFamily(@NotNull String name, int weight, boolean italic) {
        return (this.systemFonts == null) ? List.of() : findFamily(this.systemFonts.get().getFonts(), name, weight, italic).stream().map(this::copy).toList();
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
     * @param language See {@link #setLanguage(String)}.
     * @return NULL if there is none.
     */
    @Nullable
    SelectedFont findFallback(int codepoint, int weight, boolean italic, @Nullable String language) {
        OpenTypeFont font = BundledFonts.find(codepoint, language);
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

    private record Request(@NotNull List<String> names, int weight, boolean italic, @Nullable String language) {
    }

    private record Candidate(@NotNull OpenTypeFont font, int distance) {
    }

}
