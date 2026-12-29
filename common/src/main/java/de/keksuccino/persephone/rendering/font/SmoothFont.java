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
 * A font that stays sharp at every size, GUI scale and rotation, because every character gets drawn at exactly the size it has on the screen. {@link SmoothTextRenderer} draws and measures text with
 * it in a single call, and {@link SmoothText} is for text that people can click on, select or edit.
 *
 * <p>{@link SmoothFonts#NOTO_SANS} comes with Persephone and is the right font for most text. For a font with files of your own, create it once and keep it in a constant. That costs nothing until
 * something uses it.</p>
 *
 * <pre>{@code
 * public static final SmoothFont TITLE_FONT = SmoothFont.builder(FontFile.of(Identifier.fromNamespaceAndPath("mymod", "font/title.ttf"))).fallbackToNotoSans().build();
 *
 * SmoothTextRenderer.render(graphics, TITLE_FONT, "Hello!", x, y, 0xFFFFFFFF, 20.0F, true);
 * }</pre>
 *
 * <ul>
 *     <li>Text sizes and metrics are in GUI units. Text with the size {@value TextSettings#DEFAULT_SIZE} is about as big as in Minecraft's font.</li>
 *     <li>When something draws or measures text with the font for the first time, the game waits until the main file is loaded. {@link #preload()} avoids that.</li>
 *     <li>Fonts free their memory if nothing used them for a few minutes and when resources reload, and load again when they are needed. Nothing has to close them.</li>
 *     <li>Characters that none of the files have get drawn with Minecraft's pixelated font. {@link Builder#fallbackToNotoSans()} avoids that for most languages. If the main file can't get loaded,
 *     Minecraft's font draws the whole text.</li>
 *     <li>Fonts in the styles of components, like {@code minecraft:uniform}, get ignored, except if they are the {@link Builder#styleId(Identifier)} of another smooth font. That's how icons get into
 *     text. If Minecraft's font draws the whole text, all of them work.</li>
 * </ul>
 *
 * <p>Fonts can get created and preloaded in every thread. Everything else needs the main thread, except for {@link #getRevision()}. Nothing checks that, but other threads would break the caches of
 * the font.</p>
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
     * Starts a new font with its files. {@link Builder#fallbackToNotoSans()} is the easiest way to also get the characters that they don't have.
     *
     * @param file The main file. It defines the metrics of the font, like the line height. If it can't get loaded, all text gets drawn with Minecraft's font, even if the fallbacks work.
     * @param fallbacks Draw the characters that the files before them don't have, so the first file with a character wins. They only get loaded when some text needs them, and broken ones get skipped.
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
     * Starts a new font with files that are only known when it loads, like all fonts in a folder: {@code () -> FontFile.findAll(folder)}.
     *
     * <p>The first file is the main file, which defines the metrics of the font, like the line height. All others are its fallbacks. {@code findAll} sorts the files, so their names decide which one
     * is the first.</p>
     *
     * @param files Gets called in the main thread every time the font loads, so it must not do slow work. If it returns an empty list or throws an exception, all text gets drawn with Minecraft's
     * font. A font can have up to 256 files in total, all others get ignored.
     */
    @NotNull
    public static Builder builder(@NotNull IoSupplier<List<FontFile>> files) {
        return new Builder(Objects.requireNonNull(files));
    }

    /**
     * Starts to load the font in the background, so it's ready when it gets used for the first time. Otherwise, the game freezes for a moment then, because it has to wait for the main file. That's
     * most visible with big files, and if the text appears in an animation.
     *
     * <p>Loads the main file and the ones that text in the current language needs, or all files with {@link Builder#backgroundLoading(boolean) backgroundLoading(false)}. The others still load when
     * some text needs them.</p>
     *
     * <p>Call this shortly before the font is needed, because it gets freed again after 5 minutes without any use. If it's already loaded, this only keeps it in memory for longer.</p>
     *
     * <p>Works in every thread and at any time, also while the game still starts. The font loads as soon as the resources are there then.</p>
     */
    public void preload() {
        if (this.config != null) FontLifecycle.preload(this);
    }

    /**
     * Frees everything the font keeps in memory right now, except for files that other fonts use too. It loads again as soon as something uses it.
     *
     * <p>Nothing has to call this, because fonts free their memory on their own. It's only for files that changed on the drive, and to try it again right away if the font
     * {@linkplain #hasFailed() failed to load}.</p>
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
     * True if text gets drawn with Minecraft's pixelated font, because the main file can't get loaded or because this is {@link SmoothFonts#MINECRAFT}. Loads the main file and waits for it if that
     * didn't happen yet. {@link #hasFailed()} never does that.
     */
    public boolean isMinecraftFont() {
        return this.family() == null;
    }

    /**
     * True if the font tried to load its main file, but couldn't, so Minecraft's font draws its text. Failed fonts try it again after the next resource reload, after {@link #unload()}, or if nothing
     * used them for 5 minutes.
     *
     * <p>Unlike {@link #isMinecraftFont()}, this never loads anything. So it's also false as long as nothing drew or measured text with the font, even if its file is broken.</p>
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

    /**
     * The text size that the values of {@link Builder#lineHeight(float)}, {@link Builder#lineHeightOffset(float)} and {@link Builder#yOffset(float)} are meant for. Nothing else needs it. It isn't the
     * size that text gets drawn with.
     */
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

    /**
     * How far letters can reach above the baseline, like the main file says it. Use {@link #getBaseline(float)} to position something in a line, because this doesn't contain the
     * {@link Builder#yOffset(float)}. {@link Builder#lineHeight(float)} also scales this value, although the letters keep their size.
     */
    public float getAscent(float size) {
        return this.metrics().ascent(size);
    }

    /**
     * How far letters like "g" can reach below the baseline, like the main file says it. {@link Builder#lineHeight(float)} also scales this value, although the letters keep their size.
     */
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
     * Frees textures and emojis that nothing drew for a while, but keeps the files. Gets called every few seconds while the font is loaded.
     *
     * @return false if nothing used the font after the given moment, so the caller has to {@linkplain #unload() unload} it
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
     * Collects the files and the settings of a font. Everything is optional.
     *
     * <p>{@link #lineHeight(float)}, {@link #lineHeightOffset(float)} and {@link #yOffset(float)} are in GUI units for text with the {@link #baseSize(float)}, and get scaled for all other sizes. For
     * example, the default base size is 32, so {@code yOffset(3.2F)} moves text with the size 32 down by 3.2 GUI units, and text with the size 10 by 1.</p>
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
         * Sets the files for emojis. Only needed for emojis with another look, because {@link #fallbackToNotoSans()} already has colored ones.
         *
         * <p>Emojis use these files first, and all other characters use them after the other files of this font. That's why emoji fonts belong in here and not into the fallbacks, where the black and
         * white emojis of the files in front of them would win.</p>
         *
         * @param files can also be color fonts with embedded images (CBDT, sbix) or colored shapes (COLR)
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
         * Changes in which order the files get searched for a character while the game uses a certain language. For example, many characters look different in Japanese and Chinese, so the file for
         * the language has to come before the other one:
         *
         * <pre>{@code
         * SmoothFont.builder(main, chinese, japanese).language("ja_jp", main, japanese).build();
         * }</pre>
         *
         * <p>Keep the main file in the first place like here. Fonts for Chinese and Japanese also have Latin letters, so these would come from there otherwise, and look different than in all other
         * languages.</p>
         *
         * <p>The first two files of the order get loaded together with the font, because nearly all text in the language needs them. The characters of all others can be empty space for a moment, see
         * {@link #backgroundLoading(boolean)}.</p>
         *
         * @param language like in the options of Minecraft, for example {@code ja_jp}
         * @param files Have to be normal files of this font, so none of the ones for emojis or bold and italic text. All others get ignored with a warning in the log. Files of the font that are
         * missing here come after them in their normal order.
         */
        @NotNull
        public Builder language(@NotNull String language, @NotNull FontFile... files) {
            this.languageOrders.put(language.toLowerCase(Locale.ROOT), List.of(files));
            return this;
        }

        /**
         * Draws all characters that the files of this font don't have with {@link SmoothFonts#NOTO_SANS}, which has most languages, and emojis with colors. Recommended for all fonts that show
         * translations or text from users. Otherwise, missing characters get drawn with Minecraft's pixelated font, which stands out in smooth text.
         *
         * <p>The files of this font always come first, no matter when this gets called. That includes fallbacks, emojis, files for bold or italic text, and the orders for languages. There is only one
         * exception: files without colors never draw emojis that consist of multiple characters, like flags, except if they got added with {@link #emojis}.</p>
         *
         * <p>The main file still defines all metrics. If it can't get loaded, Minecraft's font draws the whole text, even with this option. The letters of Noto Sans get about as big as the ones of the
         * main file.</p>
         *
         * <p>All files together are about 14 MB, and 37 MB when they get unpacked. But only the ones that text really needs get loaded, and all fonts share them, so every further font only needs
         * memory for the characters it draws.</p>
         */
        @NotNull
        public Builder fallbackToNotoSans() {
            this.fallbackToNotoSans = true;
            return this;
        }

        /**
         * The text size that the values of {@link #lineHeight(float)}, {@link #lineHeightOffset(float)} and {@link #yOffset(float)} are meant for. They get scaled for all other sizes. Never changes
         * the size of the text itself.
         *
         * @param baseSize in GUI units, at least 1. The default is 32.
         */
        @NotNull
        public Builder baseSize(float baseSize) {
            this.baseSize = Math.max(1.0F, baseSize);
            return this;
        }

        /**
         * Gives the lines a fixed height, no matter what the main file says. The space above and below the baseline gets scaled for that, but letters, underlines and strikethroughs keep their size.
         * {@link #lineHeightOffset(float)} is better for small corrections.
         *
         * @param lineHeight in GUI units for text with the {@link #baseSize(float)}, gets scaled for all other sizes. With 0, which is the default, the main file decides.
         */
        @NotNull
        public Builder lineHeight(float lineHeight) {
            this.lineHeight = Math.max(0.0F, lineHeight);
            return this;
        }

        /**
         * Adds space at the bottom of every line, or removes some if it's negative, for fonts whose lines are too close to each other or too far away from each other. Also works together with
         * {@link #lineHeight(float)}, and gets added afterwards.
         *
         * <p>A line needs enough space for all of its letters, from the top of "Å" to the bottom of "g". Otherwise, multiple lines run into each other, and so does everything that gets drawn below or
         * behind a line, like the underlines and backgrounds in Markdown. So never use this to center a single line, {@link SmoothFont#getCenteredLineY(float, float)} does that for every font.</p>
         *
         * @param lineHeightOffset in GUI units for text with the {@link #baseSize(float)}, gets scaled for all other sizes
         */
        @NotNull
        public Builder lineHeightOffset(float lineHeightOffset) {
            this.lineHeightOffset = lineHeightOffset;
            return this;
        }

        /**
         * Moves the text down inside of its lines, or up if it's negative. The height of the lines stays the same.
         *
         * @param yOffset in GUI units for text with the {@link #baseSize(float)}, gets scaled for all other sizes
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
         * Lets the text of all other smooth fonts use this font for single parts, like icons. They need the ID as font in their style, for example with
         * {@code Style.EMPTY.withFont(new FontDescription.Resource(id))}. For icons, {@link de.keksuccino.persephone.rendering.icon.IconFont} and
         * {@link de.keksuccino.persephone.rendering.icon.Icon#toComponent()} already do all of that.
         *
         * <p>Only use this for fonts in constants, because the font stays registered until the game closes. The ID has to be unique. If another font uses the same one later, it replaces this
         * font.</p>
         *
         * <p>Characters that this font doesn't have come from the font of the text. Text that Minecraft draws itself, like with {@code graphics.text}, knows nothing about the ID. It only shows the
         * same font if there is also a normal font definition for it in the assets.</p>
         */
        @NotNull
        public Builder styleId(@NotNull Identifier id) {
            this.styleId = Objects.requireNonNull(id);
            return this;
        }

        /**
         * Centers the characters on the upper case letters of the text around them, instead of putting them on the same baseline. Made for icons, and
         * {@link de.keksuccino.persephone.rendering.icon.IconFont} already turns it on. Only has an effect if the font is a part of text in another font, which needs a {@link #styleId(Identifier)}.
         * Off by default.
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
