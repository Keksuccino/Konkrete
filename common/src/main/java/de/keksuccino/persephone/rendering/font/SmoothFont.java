package de.keksuccino.persephone.rendering.font;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.IoSupplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * A font that stays sharp at every size, GUI scale and rotation, because every character gets drawn at exactly the size it has on the screen.
 *
 * <pre>{@code
 * public static final SmoothFont TITLE_FONT = SmoothFont.builder(FontFile.of(Identifier.fromNamespaceAndPath("mymod", "font/title.ttf"))).build();
 *
 * SmoothTextRenderer.render(graphics, TITLE_FONT, "Hello!", x, y, 0xFFFFFFFF, 20.0F, true);
 * }</pre>
 *
 * <p>Persephone comes with a font for nearly all languages and for emojis: {@link SmoothFonts#NOTO_SANS}. Fonts with files of their own can use it for all characters these files don't have, see {@link Builder#fallbackToNotoSans()}.</p>
 *
 * <p>Create every font once and keep it in a constant. That costs nothing until it draws or measures something for the first time. Fonts free their memory if nothing used them for a few minutes and when
 * resources reload, and load again when they are needed. Characters that none of the files have get drawn with Minecraft's font, and so does all text while the first file can't get loaded.
 * Fonts in the styles of components get ignored, except for icons and if Minecraft's font draws the whole text.</p>
 *
 * <p>Text sizes and metrics are in GUI units. Everything here except {@link #preload()} needs the main thread.</p>
 */
public final class SmoothFont {

    @Nullable
    private final FontConfig config;
    private final FontEnvironment environment;
    private final LayoutCache layouts;
    /** NULL while the font isn't loaded. */
    @Nullable
    private FontFamily family;
    private boolean failed;
    private long lastUsedNanos;

    /**
     * @param config NULL for the font of Minecraft
     */
    SmoothFont(@Nullable FontConfig config, @NotNull FontEnvironment environment) {
        this.config = config;
        this.environment = environment;
        this.layouts = new LayoutCache(this);
    }

    /**
     * @param fallbacks draw the characters that the files before them don't have. They only get loaded when some text needs them.
     */
    @NotNull
    public static Builder builder(@NotNull FontFile file, @NotNull FontFile... fallbacks) {
        List<FontFile> files = new ArrayList<>(fallbacks.length + 1);
        files.add(Objects.requireNonNull(file));
        files.addAll(List.of(fallbacks));
        List<FontFile> allFiles = List.copyOf(files);
        return new Builder(() -> allFiles);
    }

    /**
     * For files that are only known when the font loads, like {@code () -> FontFile.findAll(folder)}. The first one is the main file, the others are its fallbacks.
     *
     * @param files gets asked every time the font loads
     */
    @NotNull
    public static Builder builder(@NotNull IoSupplier<List<FontFile>> files) {
        return new Builder(Objects.requireNonNull(files));
    }

    /**
     * Starts to load the font in the background, so it's ready when it gets used for the first time. Works in every thread and at any time, also while the game still starts.
     */
    public void preload() {
        if (this.config != null) FontLifecycle.preload(this);
    }

    /**
     * Frees everything the font keeps in memory right now, except for files that other fonts use too. It loads again as soon as something uses it.
     */
    public void unload() {
        this.failed = false;
        this.layouts.clear();
        if (this.family == null) return;
        this.family.close();
        this.family = null;
        FontLifecycle.removeActive(this);
        FontLifecycle.invalidateLayouts();
    }

    /**
     * True if text gets drawn with Minecraft's pixelated font, because the main file can't get loaded or because this is {@link SmoothFonts#MINECRAFT}. Loads the font if that didn't happen yet.
     */
    public boolean isMinecraftFont() {
        return this.family() == null;
    }

    /**
     * True if the font tried to load its main file, but couldn't. Unlike {@link #isMinecraftFont()}, this never loads anything. Failed fonts try it again after the next resource reload.
     */
    public boolean hasFailed() {
        return this.failed;
    }

    /**
     * Changes every time the same text could have another size than before, for example because resources reloaded, the language changed, or a file finished loading in the background.
     * Everything that keeps sizes or line breaks for longer has to calculate them again then. {@link SmoothText} does that on its own.
     */
    public static int getRevision() {
        return FontLifecycle.revision();
    }

    /** The unit of all sizes and offsets in the {@link Builder}. */
    public float getBaseSize() {
        return this.metrics().baseSize();
    }

    /** The distance between the tops of two lines. To center a single line, use {@link #getCenteredLineY(float, float)}, because its letters aren't in the middle of this height. */
    public float getLineHeight(float size) {
        return this.metrics().lineHeight(size);
    }

    /** The distance from the top of a line to its baseline, which is where letters like "x" stand on. */
    public float getBaseline(float size) {
        return this.metrics().baseline(size);
    }

    /** How far the font can reach above the baseline. Lines can start below that, so use {@link #getBaseline(float)} to position things. */
    public float getAscent(float size) {
        return this.metrics().ascent(size);
    }

    /** How far letters like "g" can reach below the baseline. */
    public float getDescent(float size) {
        return this.metrics().descent(size);
    }

    /** The height of upper case letters. */
    public float getCapHeight(float size) {
        return this.metrics().capHeight(size);
    }

    /**
     * The height of lower case letters like "x". Things that belong to a line of text, like the marker of a list, look centered in the middle of that height above the baseline.
     */
    public float getXHeight(float size) {
        return this.metrics().xHeight(size);
    }

    /** The distance from the baseline down to the top of an underline. */
    public float getUnderlineOffset(float size) {
        return this.metrics().underlineOffset(size);
    }

    public float getUnderlineThickness(float size) {
        return this.metrics().underlineThickness(size);
    }

    /** The distance from the baseline to the top of a strikethrough. It is negative, because it lies above the baseline. */
    public float getStrikethroughOffset(float size) {
        return this.metrics().strikethroughOffset(size);
    }

    public float getStrikethroughThickness(float size) {
        return this.metrics().strikethroughThickness(size);
    }

    /**
     * Returns the Y position a line of text has to get drawn at, so its upper case letters are exactly centered around another Y position. This is what the labels of buttons and everything else with a single line need:
     *
     * <pre>{@code
     * float textY = font.getCenteredLineY(buttonY + (buttonHeight / 2.0F), size);
     * SmoothTextRenderer.render(graphics, font, "Done", x, textY, 0xFFFFFFFF, size, true);
     * }</pre>
     *
     * <p>Lines are higher than their letters and have more space above them than below them, so text looks too low if its whole line gets centered. For text with multiple lines, center {@link SmoothText#getHeight()} instead.</p>
     *
     * @param centerY where the middle of the upper case letters should be
     */
    public float getCenteredLineY(float centerY, float size) {
        FontMetrics metrics = this.metrics();
        return centerY - metrics.baseline(size) + (metrics.capHeight(size) / 2.0F);
    }

    @NotNull
    FontMetrics metrics() {
        FontFamily family = this.family();
        return (family != null) ? family.metrics() : MinecraftFont.METRICS;
    }

    /**
     * Returns the files of the font, and loads the main one if that didn't happen yet.
     *
     * @return NULL if text has to get drawn with Minecraft's font
     */
    @Nullable
    FontFamily family() {
        if (this.config == null) return null;
        this.markUsed();
        if (this.failed) return null;
        if (this.family == null) {
            FontLifecycle.addActive(this);
            this.family = new FontFamily(this.config, this.environment);
        }
        if (this.family.load()) return this.family;
        this.failed = true;
        this.family.close();
        FontLifecycle.invalidateLayouts();
        return null;
    }

    /**
     * Has to get called at least once in every frame that shows something of the font.
     */
    void markUsed() {
        this.lastUsedNanos = FontLifecycle.frameNanos();
    }

    void startPreload() {
        if ((this.config == null) || this.failed) return;
        this.markUsed();
        if (this.family == null) {
            FontLifecycle.addActive(this);
            this.family = new FontFamily(this.config, this.environment);
        }
        this.family.preload();
    }

    /**
     * Gets called every few seconds while the font is loaded.
     *
     * @return if the font got used after the given moment
     */
    boolean cleanUp(long nowNanos, long usedAfterNanos) {
        if (this.family != null) this.family.cleanUp(nowNanos);
        return (this.lastUsedNanos - usedAfterNanos) > 0L;
    }

    void updateLanguage() {
        if (this.family != null) this.family.updateLanguage();
    }

    @NotNull
    LayoutCache layouts() {
        return this.layouts;
    }

    @NotNull
    FontEnvironment environment() {
        return this.environment;
    }

    @Override
    @NotNull
    public String toString() {
        return (this.config != null) ? this.config.name() : "minecraft";
    }

    /**
     * All sizes and offsets are in units of the {@link #baseSize(float)} and grow together with the text. Everything is optional.
     */
    public static final class Builder {

        private static final int MIN_ATLAS_PAGE_SIZE = 512;
        private static final int MAX_ATLAS_PAGE_SIZE = 4096;

        private final IoSupplier<List<FontFile>> files;
        private String name = "font";
        private List<FontFile> emojiFiles = List.of();
        private final Map<FontVariant, List<FontFile>> variantFiles = new HashMap<>();
        private final Map<String, List<FontFile>> languageOrders = new LinkedHashMap<>();
        private float baseSize = 32.0F;
        private float lineHeight = 0.0F;
        private float lineHeightOffset = 0.0F;
        private float yOffset = 0.0F;
        private float emojiScale = 1.0F;
        private boolean backgroundLoading = true;
        private boolean centered = false;
        private int atlasPageSize = 1024;
        private boolean fallbackToNotoSans = false;
        @Nullable
        private Identifier styleId;

        private Builder(@NotNull IoSupplier<List<FontFile>> files) {
            this.files = files;
        }

        /**
         * Shows up in the log and in debug tools.
         */
        @NotNull
        public Builder name(@NotNull String name) {
            this.name = Objects.requireNonNull(name);
            return this;
        }

        /**
         * Emojis use these files first, and everything else only uses them as last option. Supports color fonts with embedded images (CBDT, sbix) or colored shapes (COLR).
         */
        @NotNull
        public Builder emojis(@NotNull FontFile... files) {
            this.emojiFiles = List.of(files);
            return this;
        }

        /**
         * Bold text uses these files first. Without them, and for characters they don't have, normal letters get made thicker.
         */
        @NotNull
        public Builder bold(@NotNull FontFile... files) {
            this.variantFiles.put(FontVariant.BOLD, List.of(files));
            return this;
        }

        /**
         * Italic text uses these files first. Without them, and for characters they don't have, normal letters get tilted.
         */
        @NotNull
        public Builder italic(@NotNull FontFile... files) {
            this.variantFiles.put(FontVariant.ITALIC, List.of(files));
            return this;
        }

        /**
         * Text that is bold and italic uses these files first, and then the ones for bold and italic text.
         */
        @NotNull
        public Builder boldItalic(@NotNull FontFile... files) {
            this.variantFiles.put(FontVariant.BOLD_ITALIC, List.of(files));
            return this;
        }

        /**
         * Changes in which order the files get searched for a character while the game uses this language. For example, many characters look different in Japanese and Chinese, so the font for the language has to
         * come first. If it isn't the first file of the list, but the second one, it gets loaded together with the main file.
         *
         * @param language like in the options of Minecraft, for example {@code ja_jp}
         * @param files all of them have to be files of this font. Files that are missing here come after them in their normal order.
         */
        @NotNull
        public Builder language(@NotNull String language, @NotNull FontFile... files) {
            this.languageOrders.put(language.toLowerCase(Locale.ROOT), List.of(files));
            return this;
        }

        /**
         * Draws all characters that the files of this font don't have with the ones of {@link SmoothFonts#NOTO_SANS}, which has nearly all languages, and emojis with colors. Its files only get used if none of the other ones
         * has a character, no matter when this gets called: fallbacks, files for bold or italic text, emojis and the orders for languages always come first. Emojis that consist of multiple characters, like flags, only
         * come from files with colors or from {@link #emojis}. The main file still defines all metrics, and without it, the font still can't get used. The letters of Noto Sans get as big as the ones of the main file.
         *
         * <p>All files together are about 14 MB, and three times as much when they get unpacked, but only the ones that text really needs get loaded, and all fonts share them. Every further font only needs memory for the characters it draws.</p>
         */
        @NotNull
        public Builder fallbackToNotoSans() {
            this.fallbackToNotoSans = true;
            return this;
        }

        /**
         * Only changes the unit of the other settings, not the size of the text. The default is 32.
         */
        @NotNull
        public Builder baseSize(float baseSize) {
            this.baseSize = Math.max(1.0F, baseSize);
            return this;
        }

        /**
         * Scales the lines of the font to this height. The letters keep their size, and so do the lines below and through them. With 0, which is the default, the font decides.
         */
        @NotNull
        public Builder lineHeight(float lineHeight) {
            this.lineHeight = Math.max(0.0F, lineHeight);
            return this;
        }

        /**
         * Gets added to the line height, for fonts whose lines are too close to each other or too far away from each other.
         *
         * <p>A line needs enough space for all of its letters, from the top of "Å" to the bottom of "g". Otherwise, multiple lines run into each other, and so does everything that gets drawn below or behind a line, like the
         * underlines and backgrounds in Markdown. So never use this to center a single line, {@link SmoothFont#getCenteredLineY(float, float)} does that for every font.</p>
         */
        @NotNull
        public Builder lineHeightOffset(float lineHeightOffset) {
            this.lineHeightOffset = lineHeightOffset;
            return this;
        }

        /**
         * Moves the text down inside of its line, or up if it's negative.
         */
        @NotNull
        public Builder yOffset(float yOffset) {
            this.yOffset = yOffset;
            return this;
        }

        /**
         * The size of colored emojis compared to the text. The default is 1.
         */
        @NotNull
        public Builder emojiScale(float emojiScale) {
            this.emojiScale = (emojiScale > 0.0F) ? emojiScale : 1.0F;
            return this;
        }

        /**
         * By default, all files that aren't needed for normal text in the current language load in the background when some text needs them for the first time. Their characters are an empty space until then,
         * and {@link SmoothFont#getRevision()} changes afterwards. With {@code false}, the game waits for them, which can freeze it for a moment.
         */
        @NotNull
        public Builder backgroundLoading(boolean backgroundLoading) {
            this.backgroundLoading = backgroundLoading;
            return this;
        }

        /**
         * For icon fonts. Lets all other smooth fonts use this font for text whose style has this font ID, like with {@code Style.EMPTY.withFont(new FontDescription.Resource(id))}. This is how icons can be part of a text.<br>
         * Minecraft's own font knows nothing about that. It only shows the same font if there is also a normal font definition for this ID in the assets.
         */
        @NotNull
        public Builder styleId(@NotNull Identifier id) {
            this.styleId = Objects.requireNonNull(id);
            return this;
        }

        /**
         * For icon fonts. Centers the characters on the letters next to them if they are part of text in another font, instead of putting them on the same baseline.
         */
        @NotNull
        public Builder centered(boolean centered) {
            this.centered = centered;
            return this;
        }

        /**
         * The size of the textures the characters get collected in, from 512 to 4096. The default is 1024, which needs 4 MB per texture. Fonts that only draw a few small characters, like icon fonts, save memory with 512.
         */
        @NotNull
        public Builder atlasPageSize(int atlasPageSize) {
            this.atlasPageSize = Math.clamp(atlasPageSize, MIN_ATLAS_PAGE_SIZE, MAX_ATLAS_PAGE_SIZE);
            return this;
        }

        @NotNull
        public SmoothFont build() {
            return this.build(FontEnvironment.CLIENT);
        }

        @NotNull
        SmoothFont build(@NotNull FontEnvironment environment) {
            FontLayer ownFiles = new FontLayer(this.files, this.emojiFiles, Map.copyOf(this.variantFiles), Map.copyOf(this.languageOrders), 0.0F);
            List<FontLayer> layers = this.fallbackToNotoSans ? List.of(ownFiles, environment.notoSans().layer()) : List.of(ownFiles);
            FontConfig config = new FontConfig(this.name, layers, this.baseSize, this.lineHeight, this.lineHeightOffset, this.yOffset, this.emojiScale, this.backgroundLoading, this.centered, this.atlasPageSize);
            SmoothFont font = new SmoothFont(config, environment);
            if (this.styleId != null) StyleFonts.register(this.styleId, font);
            return font;
        }

    }

}
