package de.keksuccino.persephone.rendering.font;

import com.mojang.blaze3d.font.GlyphInfo;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.resources.language.FormattedBidiReorder;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringDecomposer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Builds fonts from the bundled files without a running game. Minecraft's font draws every character with the same width here.
 */
public final class TestFonts {

    public static final String BASE = "noto_sans/noto_sans.woff2";
    static final String JAPANESE = "noto_sans/noto_sans_jp.woff2";
    static final String KOREAN = "noto_sans/noto_sans_kr.woff2";
    static final String SIMPLIFIED_CHINESE = "noto_sans/noto_sans_sc.woff2";
    static final String COLOR_EMOJI = "noto_sans/noto_color_emoji.woff2";
    static final String MONO_EMOJI = "noto_sans/noto_sans_emoji.woff2";
    static final String MATERIAL_ICONS = "material_icons.woff2";
    static final float MINECRAFT_ADVANCE = 0.6F;
    static final float EMOJI_SCALE = 0.86F;

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private TestFonts() {
    }

    @NotNull
    static InputStream open(@NotNull String file) throws FileNotFoundException {
        InputStream in = TestFonts.class.getResourceAsStream("/assets/persephone/font/" + file);
        if (in == null) throw new FileNotFoundException(file);
        return in;
    }

    @NotNull
    static byte[] read(@NotNull String file) throws Exception {
        try (InputStream in = open(file)) {
            return in.readAllBytes();
        }
    }

    /**
     * Files with "emoji" in their name become emoji files. Nothing loads in the background.
     */
    @NotNull
    public static SmoothFont font(@NotNull String... files) {
        return font(new Environment(), builder -> builder, files);
    }

    @NotNull
    static SmoothFont font(@NotNull Environment environment, @NotNull UnaryOperator<SmoothFont.Builder> settings, @NotNull String... files) {
        List<FontFile> regular = Arrays.stream(files).filter(file -> !file.contains("emoji")).map(environment::file).toList();
        FontFile[] emojis = Arrays.stream(files).filter(file -> file.contains("emoji")).map(environment::file).toArray(FontFile[]::new);
        return settings.apply(SmoothFont.builder(() -> regular).emojis(emojis).emojiScale(EMOJI_SCALE).backgroundLoading(false)).build(environment);
    }

    /**
     * The real font class of Minecraft, but it can only measure text.
     *
     * @param advance the width of every character. Bold ones are 1 wider.
     */
    @NotNull
    public static Font minecraftFont(float advance) {
        BakedGlyph glyph = new BakedGlyph() {

            @Override
            @NotNull
            public GlyphInfo info() {
                return GlyphInfo.simple(advance);
            }

            @Override
            @Nullable
            public TextRenderable.Styled createGlyph(float x, float y, int color, int shadowColor, @NotNull Style style, float boldOffset, float shadowOffset) {
                return null;
            }

        };
        GlyphSource glyphs = new GlyphSource() {

            @Override
            @NotNull
            public BakedGlyph getGlyph(int codepoint) {
                return glyph;
            }

            @Override
            @NotNull
            public BakedGlyph getRandomGlyph(@NotNull RandomSource random, int width) {
                return glyph;
            }

        };
        return new Font(new Font.Provider() {

            @Override
            @NotNull
            public GlyphSource glyphs(@NotNull FontDescription font) {
                return glyphs;
            }

            @Override
            @NotNull
            public EffectGlyph effect() {
                throw new UnsupportedOperationException();
            }

        });
    }

    @NotNull
    static TextContent content(@NotNull String text) {
        return content(text, LayoutOptions.MULTILINE);
    }

    @NotNull
    static TextContent content(@NotNull String text, @NotNull LayoutOptions options) {
        TextContent content = new TextContent(4).reset(options, TextOrder.VISUAL);
        StringDecomposer.iterateFormatted(text, Style.EMPTY, content);
        return content;
    }

    @NotNull
    static GlyphLayout layout(@NotNull SmoothFont font, @NotNull String text) {
        return font.layouts().get(text, LayoutOptions.MULTILINE, true);
    }

    /**
     * The language of the tests goes from left to right, so this uses one that changes the order of text like the game does it for Arabic and Hebrew.
     */
    static <T> T withRightToLeftLanguage(@NotNull Supplier<T> action) {
        Language previous = Language.getInstance();
        Language.inject(new RightToLeftLanguage());
        try {
            return action.get();
        } finally {
            Language.inject(previous);
        }
    }

    private static final class RightToLeftLanguage extends Language {

        @Override
        @NotNull
        public String getOrDefault(String key, String defaultValue) {
            return defaultValue;
        }

        @Override
        public boolean has(String key) {
            return false;
        }

        @Override
        public boolean isDefaultRightToLeft() {
            return true;
        }

        @Override
        public FormattedCharSequence getVisualOrder(FormattedText text) {
            return FormattedBidiReorder.reorder(text, true);
        }

    }

    static final class Environment implements FontEnvironment {

        final Map<String, Integer> loads = new ConcurrentHashMap<>();
        final List<Texture> textures = new ArrayList<>();
        final NotoSans notoSans = new NotoSans(file -> this.file(file.path().substring("font/".length())));
        String language = "en_us";

        /**
         * Always creates a new object, so only fonts that get the same one share the loaded file.
         */
        @NotNull
        FontFile file(@NotNull String file) {
            return FontFile.of(file, () -> {
                this.loads.merge(file, 1, Integer::sum);
                return open(file);
            });
        }

        int loadsOf(@NotNull String file) {
            return this.loads.getOrDefault(file, 0);
        }

        @Override
        @NotNull
        public String language() {
            return this.language;
        }

        @Override
        public float minecraftAdvance(int codepoint, @NotNull Style style) {
            return MINECRAFT_ADVANCE;
        }

        @Override
        @NotNull
        public GlyphTexture createTexture(@NotNull String fontName, int size) {
            Texture texture = new Texture();
            this.textures.add(texture);
            return texture;
        }

        @Override
        @NotNull
        public NotoSans notoSans() {
            return this.notoSans;
        }

    }

    static final class Texture implements GlyphTexture {

        boolean closed;

        @Override
        public void write(@NotNull ByteBuffer rgba, int x, int y, int width, int height) {
            if (this.closed || (rgba.remaining() != (width * height * 4))) throw new IllegalStateException();
        }

        @Override
        @NotNull
        public TextureSetup setup() {
            return TextureSetup.noTexture();
        }

        @Override
        public void close() {
            this.closed = true;
        }

    }

}
