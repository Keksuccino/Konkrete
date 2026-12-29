package de.keksuccino.persephone.rendering.font;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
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
    /** Some main files have extremely small or big letters. The letters of other files still have to stay readable and fit into the lines. */
    private static final float MIN_LETTER_SCALE = 0.7F;
    private static final float MAX_LETTER_SCALE = 1.4F;

    private final FontConfig config;
    private final FontEnvironment environment;
    /** The files of every {@link FontLayer} that have no variant and no emojis, in their normal order. */
    private final List<List<FontFile>> regularFiles = new ArrayList<>();
    private final FontFace[] faces;
    /** For every {@link GlyphLook} and {@link FontVariant}, in which order the files of every layer get searched for characters. */
    private final int[][][] orders = new int[GlyphLook.COUNT * FontVariant.COUNT][][];
    /** The files that already got found, in the same order as {@link #orders}. */
    private final Int2IntOpenHashMap[] foundFaces = new Int2IntOpenHashMap[this.orders.length];
    private final Int2ObjectOpenHashMap<IconGlyph> icons = new Int2ObjectOpenHashMap<>();
    private String language = "";
    @Nullable
    private FontMetrics metrics;
    @Nullable
    private GlyphAtlas atlas;

    FontFamily(@NotNull FontConfig config, @NotNull FontEnvironment environment) {
        this.config = config;
        this.environment = environment;
        List<FontFace> faces = new ArrayList<>();
        // The files without a variant come first, so the main file always is the first one
        for (FontLayer layer : config.layers()) {
            this.regularFiles.add(this.findFiles(layer));
            this.addFaces(faces, layer, this.regularFiles.getLast(), false, FontVariant.PLAIN);
        }
        for (FontLayer layer : config.layers()) {
            this.addFaces(faces, layer, layer.emojiFiles(), true, FontVariant.PLAIN);
            for (FontVariant variant : FontVariant.values()) {
                this.addFaces(faces, layer, layer.variantFiles().getOrDefault(variant, List.of()), false, variant);
            }
        }
        if (faces.size() > GlyphAtlas.MAX_FACES) LOGGER.error("[PERSEPHONE] The font '{}' has {} files, but only the first {} of them can get used!", config.name(), faces.size(), GlyphAtlas.MAX_FACES);
        this.faces = faces.stream().limit(GlyphAtlas.MAX_FACES).toArray(FontFace[]::new);
        this.updateLanguage();
    }

    @NotNull
    private List<FontFile> findFiles(@NotNull FontLayer layer) {
        try {
            List<FontFile> files = List.copyOf(new LinkedHashSet<>(layer.files().get()));
            if (files.isEmpty()) LOGGER.error("[PERSEPHONE] There are no files for the font '{}'!", this.config.name());
            return files;
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] Failed to find the files of the font '{}'!", this.config.name(), ex);
            return List.of();
        }
    }

    /**
     * Multiple layers can have the same file, but it only gets added for the first one.
     */
    private void addFaces(@NotNull List<FontFace> faces, @NotNull FontLayer layer, @NotNull List<FontFile> files, boolean emoji, @NotNull FontVariant variant) {
        for (FontFile file : files) {
            if (faces.stream().noneMatch(face -> face.isSame(file, emoji, variant.ordinal()))) faces.add(new FontFace(file, emoji, variant.ordinal(), layer.capHeight()));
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
        LoadedFace main = this.regularFiles.getFirst().isEmpty() ? null : this.faces[0].get();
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
        int layerCount = this.config.layers().size();
        int[][] regular = new int[layerCount][];
        for (int i = 0; i < layerCount; i++) {
            regular[i] = this.orderRegularFaces(this.config.layers().get(i).languageOrders().getOrDefault(language, List.of()), this.regularFiles.get(i));
        }
        for (FontVariant variant : FontVariant.values()) {
            int[][] text = new int[layerCount][];
            int[][] emoji = new int[layerCount][];
            for (int i = 0; i < layerCount; i++) {
                FontLayer layer = this.config.layers().get(i);
                int[] emojiFaces = this.findFaces(layer.emojiFiles(), true, FontVariant.PLAIN);
                int[] textFaces = concat(this.findVariantFaces(layer, variant), regular[i]);
                text[i] = concat(textFaces, emojiFaces);
                emoji[i] = concat(emojiFaces, textFaces);
            }
            this.orders[orderIndex(GlyphLook.TEXT, variant.ordinal())] = text;
            this.orders[orderIndex(GlyphLook.EMOJI, variant.ordinal())] = emoji;
            this.orders[orderIndex(GlyphLook.EMOJI_SEQUENCE, variant.ordinal())] = emoji;
        }
        this.updateAwaitedFaces(language, regular);
    }

    private static int orderIndex(@NotNull GlyphLook look, int variant) {
        return (look.ordinal() * FontVariant.COUNT) + variant;
    }

    /**
     * Text waits for the main file, and for the two that the first layer with an own order for the language searches first, because nearly every character needs them. Without that, all text would be invisible for a moment.
     */
    private void updateAwaitedFaces(@NotNull String language, @NotNull int[][] regular) {
        IntOpenHashSet neededByLanguage = new IntOpenHashSet();
        for (int i = 0; (i < regular.length) && neededByLanguage.isEmpty(); i++) {
            if (this.config.layers().get(i).languageOrders().containsKey(language)) Arrays.stream(regular[i]).limit(2L).forEach(neededByLanguage::add);
        }
        for (int i = 0; i < this.faces.length; i++) {
            this.faces[i].setAwaited(!this.config.backgroundLoading() || (i == 0) || neededByLanguage.contains(i));
            if (neededByLanguage.contains(i)) this.faces[i].preload();
        }
    }

    @NotNull
    private int[] orderRegularFaces(@NotNull List<FontFile> preferredFiles, @NotNull List<FontFile> files) {
        LinkedHashSet<FontFile> order = new LinkedHashSet<>();
        for (FontFile file : preferredFiles) {
            if (files.contains(file)) {
                order.add(file);
            } else {
                LOGGER.warn("[PERSEPHONE] The font '{}' has an own order for the language '{}', but this file is no part of the font: {}", this.config.name(), this.language, file);
            }
        }
        order.addAll(files);
        return this.findFaces(order, false, FontVariant.PLAIN);
    }

    @NotNull
    private int[] findVariantFaces(@NotNull FontLayer layer, @NotNull FontVariant variant) {
        if (variant == FontVariant.PLAIN) return new int[0];
        int[] faces = this.findFaces(layer.variantFiles().getOrDefault(variant, List.of()), false, variant);
        return (variant == FontVariant.BOLD_ITALIC) ? concat(faces, this.findVariantFaces(layer, FontVariant.BOLD), this.findVariantFaces(layer, FontVariant.ITALIC)) : faces;
    }

    @NotNull
    private int[] findFaces(@NotNull Collection<FontFile> files, boolean emoji, @NotNull FontVariant variant) {
        return files.stream().mapToInt(file -> this.indexOf(file, emoji, variant)).filter(index -> index >= 0).toArray();
    }

    /**
     * Returns -1 if the font has too many files, and this is one of those that don't get used.
     */
    private int indexOf(@NotNull FontFile file, boolean emoji, @NotNull FontVariant variant) {
        for (int i = 0; i < this.faces.length; i++) {
            if (this.faces[i].isSame(file, emoji, variant.ordinal())) return i;
        }
        return -1;
    }

    @NotNull
    private static int[] concat(@NotNull int[]... arrays) {
        return Arrays.stream(arrays).flatMapToInt(Arrays::stream).toArray();
    }

    /**
     * Finds the file that draws a character. The result is only final if it isn't {@link #PENDING}.
     *
     * @param codepoint the first one of the character
     * @param variant see {@link FontVariant}
     * @return the index of the file, {@link #MISSING} or {@link #PENDING}
     */
    int findFace(int codepoint, int variant, @NotNull GlyphLook look) {
        int orderIndex = orderIndex(look, variant);
        Int2IntOpenHashMap found = this.foundFaces[orderIndex];
        if (found == null) {
            found = new Int2IntOpenHashMap();
            found.defaultReturnValue(UNKNOWN);
            this.foundFaces[orderIndex] = found;
        }
        int face = found.get(codepoint);
        if (face != UNKNOWN) return face;
        face = this.searchLayers(codepoint, this.orders[orderIndex], look);
        if (face != PENDING) found.put(codepoint, face);
        return face;
    }

    private int searchLayers(int codepoint, @NotNull int[][] layers, @NotNull GlyphLook look) {
        for (int i = 0; i < layers.length; i++) {
            int face = this.searchFace(codepoint, layers[i], look, (i + 1) < layers.length);
            if (face != MISSING) return face;
        }
        return MISSING;
    }

    /**
     * @param moreLayers if there are other files left for characters that these ones can't draw completely
     */
    private int searchFace(int codepoint, @NotNull int[] order, @NotNull GlyphLook look, boolean moreLayers) {
        int coloredFace = MISSING;
        for (int index : order) {
            FontFace face = this.faces[index];
            if (!face.file().isUsedFor(codepoint)) continue;
            if (face.isPending()) return PENDING;
            LoadedFace loaded = face.get();
            if ((loaded == null) || !loaded.canDisplay(codepoint)) continue;
            if ((look == GlyphLook.EMOJI_SEQUENCE) && moreLayers && !face.isEmoji() && !canHavePicture(loaded, codepoint)) continue;
            if ((look != GlyphLook.TEXT) || !loaded.hasColorGlyphs() || !loaded.isColorGlyph(loaded.glyphOf(codepoint))) return index;
            // Normal characters, like a heart that isn't meant as emoji, should only get colorful if there is no other option
            if (coloredFace == MISSING) coloredFace = index;
        }
        return coloredFace;
    }

    /**
     * Guesses from the first character of an emoji if a file could have a picture for the whole emoji. That's the case if the glyph of this character is colored, or if it's invisible, because emoji
     * fonts only have digits to build emojis like 1️⃣ from them. A visible glyph without colors, like the digits in fonts for text, means that the file only has the normal character.
     */
    private static boolean canHavePicture(@NotNull LoadedFace face, int codepoint) {
        if (!face.hasColorGlyphs()) return false;
        int glyph = face.glyphOf(codepoint);
        return face.isColorGlyph(glyph) || !face.isVisible(glyph);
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
     * How much bigger the letters of a file have to get, so they are as big as the ones of the main file. Colored emojis have their own {@linkplain #emojiScale() scale}.
     */
    float letterScale(int index) {
        float capHeight = this.faces[index].capHeight();
        float mainCapHeight = this.metrics().capHeightEm();
        // Icon fonts can be the main file too, and don't have any letters
        return ((capHeight > 0.0F) && (mainCapHeight > 0.0F)) ? Math.clamp(mainCapHeight / capHeight, MIN_LETTER_SCALE, MAX_LETTER_SCALE) : 1.0F;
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
        int face = this.findFace(codepoint, FontVariant.PLAIN.ordinal(), GlyphLook.TEXT);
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
            face.cleanUp(nowNanos);
        }
    }

    void close() {
        if (this.atlas != null) this.atlas.close();
        for (FontFace face : this.faces) {
            face.close();
        }
    }

}
