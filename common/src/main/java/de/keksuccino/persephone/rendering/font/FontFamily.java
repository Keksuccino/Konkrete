package de.keksuccino.persephone.rendering.font;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Everything a {@link SmoothFont} has in memory while it is in use: its files, its textures, and which file draws which character.
 */
final class FontFamily {

    /** None of the files has the character. */
    static final int MISSING = -1;
    /** The file that probably has the character still loads. */
    static final int PENDING = -2;

    private static final Logger LOGGER = LogManager.getLogger();
    private static final int UNKNOWN = -3;

    private final FontConfig config;
    private final FontEnvironment environment;
    private final List<FontFile> regularFiles;
    private final FontFace[] faces;
    /** For every {@link FontVariant}, in which order the files get searched for characters. The first half is for normal characters, the second one for emojis. */
    private final int[][] orders = new int[FontVariant.COUNT * 2][];
    /** The files that already got found, in the same order as {@link #orders}. */
    private final Int2IntOpenHashMap[] foundFaces = new Int2IntOpenHashMap[FontVariant.COUNT * 2];
    private final Int2ObjectOpenHashMap<IconGlyph> icons = new Int2ObjectOpenHashMap<>();
    private String language = "";
    @Nullable
    private FontMetrics metrics;
    @Nullable
    private GlyphAtlas atlas;

    FontFamily(@NotNull FontConfig config, @NotNull FontEnvironment environment) {
        this.config = config;
        this.environment = environment;
        this.regularFiles = findFiles(config);
        List<FontFace> faces = new ArrayList<>();
        this.addFaces(faces, this.regularFiles, false, FontVariant.PLAIN);
        this.addFaces(faces, config.emojiFiles(), true, FontVariant.PLAIN);
        for (FontVariant variant : FontVariant.values()) {
            this.addFaces(faces, config.variantFiles().getOrDefault(variant, List.of()), false, variant);
        }
        if (faces.size() > GlyphAtlas.MAX_FACES) {
            LOGGER.error("[PERSEPHONE] The font '{}' has {} files, but only the first {} of them can get used!", config.name(), faces.size(), GlyphAtlas.MAX_FACES);
            faces = faces.subList(0, GlyphAtlas.MAX_FACES);
        }
        this.faces = faces.toArray(FontFace[]::new);
        this.updateLanguage();
    }

    @NotNull
    private static List<FontFile> findFiles(@NotNull FontConfig config) {
        try {
            List<FontFile> files = List.copyOf(new LinkedHashSet<>(config.files().get()));
            if (files.isEmpty()) LOGGER.error("[PERSEPHONE] There are no files for the font '{}'!", config.name());
            return files;
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] Failed to find the files of the font '{}'!", config.name(), ex);
            return List.of();
        }
    }

    private void addFaces(@NotNull List<FontFace> faces, @NotNull Collection<FontFile> files, boolean emoji, @NotNull FontVariant variant) {
        for (FontFile file : files) {
            faces.add(new FontFace(file, emoji, variant.ordinal()));
        }
    }

    /**
     * Loads the main file if that didn't happen yet, and waits for it.
     *
     * @return false if the font can't get used
     */
    boolean load() {
        if (this.metrics != null) return true;
        // Without main file, nothing would define the metrics
        LoadedFace main = this.regularFiles.isEmpty() ? null : this.faces[0].get();
        if (main == null) {
            LOGGER.warn("[PERSEPHONE] The font '{}' can't get used, so its text gets drawn with Minecraft's font until the next resource reload.", this.config.name());
            return false;
        }
        this.metrics = FontMetrics.measure(main, this.config);
        this.atlas = new GlyphAtlas(this.config.atlasPageSize(), size -> this.environment.createTexture(this.config.name(), size));
        return true;
    }

    /**
     * Starts to load everything that normal text in the current language needs.
     */
    void preload() {
        for (FontFace face : this.faces) {
            if (face.isAwaited()) face.preload();
        }
    }

    /**
     * Changes the order in which the files get searched if the language of the game changed.
     */
    void updateLanguage() {
        String language = this.environment.language();
        if (language.equals(this.language)) return;
        this.language = language;
        Arrays.fill(this.foundFaces, null);
        int[] regular = this.orderRegularFaces(this.config.languageOrders().getOrDefault(language, List.of()));
        int[] emojis = this.findFaces(true, FontVariant.PLAIN);
        for (FontVariant variant : FontVariant.values()) {
            int[] text = (variant == FontVariant.PLAIN) ? regular : concat(this.findFaces(false, variant), regular);
            if (variant == FontVariant.BOLD_ITALIC) text = concat(this.findFaces(false, FontVariant.BOLD_ITALIC), this.findFaces(false, FontVariant.BOLD), this.findFaces(false, FontVariant.ITALIC), regular);
            this.orders[variant.ordinal()] = concat(text, emojis);
            this.orders[variant.ordinal() + FontVariant.COUNT] = concat(emojis, text);
        }
        this.updateAwaitedFaces(language, regular);
    }

    /**
     * Text waits for the main file, and for the one that the language needs for nearly every character. Without the second one, all text would be invisible for a moment.
     */
    private void updateAwaitedFaces(@NotNull String language, @NotNull int[] regular) {
        for (int i = 0; i < this.faces.length; i++) {
            boolean neededByLanguage = this.config.languageOrders().containsKey(language) && (((regular.length > 0) && (i == regular[0])) || ((regular.length > 1) && (i == regular[1])));
            this.faces[i].setAwaited(!this.config.backgroundLoading() || (i == 0) || neededByLanguage);
            if (neededByLanguage) this.faces[i].preload();
        }
    }

    @NotNull
    private int[] orderRegularFaces(@NotNull List<FontFile> preferredFiles) {
        LinkedHashSet<Integer> order = new LinkedHashSet<>();
        for (FontFile file : preferredFiles) {
            int index = this.regularFiles.indexOf(file);
            if (index >= 0) {
                order.add(index);
            } else {
                LOGGER.warn("[PERSEPHONE] The font '{}' has an own order for the language '{}', but this file is no part of the font: {}", this.config.name(), this.language, file);
            }
        }
        for (int i = 0; i < Math.min(this.regularFiles.size(), this.faces.length); i++) {
            order.add(i);
        }
        return order.stream().mapToInt(Integer::intValue).toArray();
    }

    @NotNull
    private int[] findFaces(boolean emoji, @NotNull FontVariant variant) {
        int[] found = new int[this.faces.length];
        int count = 0;
        for (int i = this.regularFiles.size(); i < this.faces.length; i++) {
            if ((this.faces[i].isEmoji() == emoji) && (this.faces[i].variant() == variant.ordinal())) found[count++] = i;
        }
        return Arrays.copyOf(found, count);
    }

    @NotNull
    private static int[] concat(@NotNull int[]... arrays) {
        return Arrays.stream(arrays).flatMapToInt(Arrays::stream).toArray();
    }

    /**
     * Finds the file that draws a character. The result is only final if it isn't {@link #PENDING}.
     *
     * @param variant see {@link FontVariant}
     * @param emoji if the character should look like a colored emoji
     * @return the index of the file, {@link #MISSING} or {@link #PENDING}
     */
    int findFace(int codepoint, int variant, boolean emoji) {
        int orderIndex = variant + (emoji ? FontVariant.COUNT : 0);
        Int2IntOpenHashMap found = this.foundFaces[orderIndex];
        if (found == null) {
            found = new Int2IntOpenHashMap();
            found.defaultReturnValue(UNKNOWN);
            this.foundFaces[orderIndex] = found;
        }
        int face = found.get(codepoint);
        if (face != UNKNOWN) return face;
        face = this.searchFace(codepoint, this.orders[orderIndex], emoji);
        if (face != PENDING) found.put(codepoint, face);
        return face;
    }

    private int searchFace(int codepoint, @NotNull int[] order, boolean emoji) {
        int coloredFace = MISSING;
        for (int index : order) {
            FontFace face = this.faces[index];
            if (!face.file().supportsScriptOf(codepoint)) continue;
            if (face.isPending()) return PENDING;
            LoadedFace loaded = face.get();
            if ((loaded == null) || !loaded.canDisplay(codepoint)) continue;
            if (emoji || !loaded.hasColorGlyphs() || !loaded.isColorGlyph(loaded.glyphOf(codepoint))) return index;
            // Normal characters, like a heart that isn't meant as emoji, should only get colorful if there is no other option
            if (coloredFace == MISSING) coloredFace = index;
        }
        return coloredFace;
    }

    /**
     * Only call this for files that {@link #findFace} returned. Loads the file again if necessary.
     */
    @Nullable
    LoadedFace face(int index) {
        return this.faces[index].get();
    }

    /**
     * How the glyphs of a file have to get changed to look like the wanted variant. Files that already are bold don't have to get made thicker.
     */
    int synthesizedVariant(int index, int variant) {
        return variant & ~this.faces[index].variant();
    }

    /**
     * Finds the glyph of an icon.
     *
     * @return NULL if the font has no visible glyph for the character, or if its file still loads
     */
    @Nullable
    IconGlyph findIcon(int codepoint) {
        IconGlyph icon = this.icons.get(codepoint);
        if ((icon != null) || this.icons.containsKey(codepoint)) return icon;
        int face = this.findFace(codepoint, FontVariant.PLAIN.ordinal(), false);
        if (face == PENDING) return null;
        LoadedFace loaded = (face != MISSING) ? this.face(face) : null;
        if (loaded != null) {
            icon = IconGlyph.load(loaded, face, codepoint);
        } else {
            LOGGER.warn("[PERSEPHONE] The font '{}' has no icon for the character {}!", this.config.name(), String.format("U+%04X", codepoint));
        }
        this.icons.put(codepoint, icon);
        return icon;
    }

    @NotNull
    FontMetrics metrics() {
        if (this.metrics == null) throw new IllegalStateException("The font isn't loaded");
        return this.metrics;
    }

    @NotNull
    GlyphAtlas atlas() {
        if (this.atlas == null) throw new IllegalStateException("The font isn't loaded");
        return this.atlas;
    }

    float emojiScale() {
        return this.config.emojiScale();
    }

    boolean isCentered() {
        return this.config.centered();
    }

    void cleanUp(long nowNanos) {
        if (this.atlas != null) this.atlas.cleanUp(nowNanos);
        for (FontFace face : this.faces) {
            face.cleanUp();
        }
    }

    void close() {
        if (this.atlas != null) this.atlas.close();
    }

}
