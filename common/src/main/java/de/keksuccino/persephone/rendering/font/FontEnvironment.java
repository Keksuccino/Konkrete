package de.keksuccino.persephone.rendering.font;

import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;

/**
 * What fonts need to know about the running game.
 */
interface FontEnvironment {

    FontEnvironment CLIENT = new FontEnvironment() {

        @Override
        @NotNull
        public String language() {
            return FontLifecycle.language();
        }

        @Override
        public float minecraftAdvance(int codepoint, @NotNull Style style) {
            return MinecraftFont.advance(codepoint, style);
        }

        @Override
        @NotNull
        public GlyphTexture createTexture(@NotNull String fontName, int size) {
            return new GpuGlyphTexture(fontName, size);
        }

        @Override
        @NotNull
        public NotoSans notoSans() {
            return NotoSans.BUNDLED;
        }

    };

    /**
     * The language code in lower case, for example {@code ja_jp}.
     */
    @NotNull
    String language();

    /**
     * How wide Minecraft's font draws a character, compared to the text size.
     */
    float minecraftAdvance(int codepoint, @NotNull Style style);

    @NotNull
    GlyphTexture createTexture(@NotNull String fontName, int size);

    /**
     * The files for all fonts that use Noto Sans as fallback.
     */
    @NotNull
    NotoSans notoSans();

}
