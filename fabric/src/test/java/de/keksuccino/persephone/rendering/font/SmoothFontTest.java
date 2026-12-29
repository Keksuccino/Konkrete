package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.rendering.icon.Icon;
import de.keksuccino.persephone.rendering.icon.MaterialIcons;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SmoothFontTest {

    private static final float SIZE = 10.0F;
    private static final float TOLERANCE = 1.0E-3F;

    private final TestFonts.Environment environment = new TestFonts.Environment();

    @Test
    void filesOnlyLoadWhenTextNeedsThem() {
        SmoothFont font = TestFonts.font(this.environment, builder -> builder, TestFonts.BASE, TestFonts.JAPANESE, TestFonts.COLOR_EMOJI);
        assertFalse(font.hasFailed());
        assertEquals(0, this.environment.loadsOf(TestFonts.BASE));
        TestFonts.layout(font, "Hello");
        assertEquals(1, this.environment.loadsOf(TestFonts.BASE));
        assertEquals(0, this.environment.loadsOf(TestFonts.JAPANESE));
        TestFonts.layout(font, "日本");
        assertEquals(1, this.environment.loadsOf(TestFonts.JAPANESE));
        assertEquals(0, this.environment.loadsOf(TestFonts.COLOR_EMOJI));
        TestFonts.layout(font, "日 😀");
        assertEquals(1, this.environment.loadsOf(TestFonts.JAPANESE));
        assertEquals(1, this.environment.loadsOf(TestFonts.COLOR_EMOJI));
    }

    @Test
    void filesForOtherScriptsDontLoad() {
        FontFile japanese = this.environment.file(TestFonts.JAPANESE).onlyFor(Character.UnicodeScript.HAN);
        SmoothFont font = SmoothFont.builder(this.environment.file(TestFonts.BASE), japanese).backgroundLoading(false).build(this.environment);
        assertEquals(1, TestFonts.layout(font, "ก").minecraftRuns.length);
        assertEquals(0, this.environment.loadsOf(TestFonts.JAPANESE));
        assertEquals(1, TestFonts.layout(font, "日").glyphCount);
        // Symbols belong to no script, so every file could have them
        assertEquals(1, TestFonts.layout(font, "①").glyphCount);
        // Private characters belong to other fonts, but unknown ones can be new emojis
        assertFalse(japanese.isUsedFor(0xE000));
        assertTrue(japanese.isUsedFor(0x1FAFF));
    }

    @Test
    void minecraftReplacesFontsThatCantLoad() {
        AtomicBoolean available = new AtomicBoolean(false);
        List<String> attempts = new ArrayList<>();
        SmoothFont font = SmoothFont.builder(FontFile.of("missing.ttf", () -> {
            attempts.add("load");
            if (!available.get()) throw new FileNotFoundException();
            return TestFonts.open(TestFonts.BASE);
        })).build(this.environment);
        for (int i = 0; i < 10; i++) {
            assertTrue(font.isMinecraftFont());
            assertEquals(5.0F * TestFonts.MINECRAFT_ADVANCE * SIZE, SmoothTextRenderer.getWidth(font, "Hello", SIZE), TOLERANCE);
        }
        assertTrue(font.hasFailed());
        assertEquals(1, attempts.size(), "failed fonts must not try it again in every frame");
        assertEquals(9.0F, font.getLineHeight(SIZE), TOLERANCE);
        assertEquals(7.0F, font.getBaseline(SIZE), TOLERANCE);
        SmoothText text = SmoothText.of(font, "Hello Hello", TextSettings.builder().maxWidth(55.0F).build());
        assertEquals(2, text.getLineCount(), "everything else still works");

        available.set(true);
        font.unload();
        assertFalse(font.hasFailed());
        assertFalse(font.isMinecraftFont());
        assertEquals(1, text.getLineCount(), "existing text notices that the font is there");
    }

    @Test
    void minecraftFontNeverFails() {
        SmoothFont font = new SmoothFont(null, this.environment);
        assertTrue(font.isMinecraftFont());
        assertFalse(font.hasFailed());
        assertEquals(1, TestFonts.layout(font, "§nab c").minecraftRuns.length);
        // Minecraft also draws the lines of its own text
        assertFalse(TestFonts.layout(font, "§nab c").hasSmoothParts());
    }

    @Test
    void brokenFallbacksGetSkipped() {
        FontFile broken = FontFile.of("broken.ttf", () -> new ByteArrayInputStream(new byte[100]));
        SmoothFont font = SmoothFont.builder(this.environment.file(TestFonts.BASE), broken, this.environment.file(TestFonts.JAPANESE)).backgroundLoading(false).build(this.environment);
        GlyphLayout layout = TestFonts.layout(font, "日");
        assertEquals(1, layout.glyphCount);
        assertEquals(2, layout.glyphFaces[0]);
    }

    @Test
    void textLeavesSpaceWhileAFileLoadsInTheBackground() throws Exception {
        CountDownLatch opened = new CountDownLatch(1);
        CountDownLatch released = new CountDownLatch(1);
        CountDownLatch read = new CountDownLatch(1);
        FontFile slow = FontFile.of("slow.ttf", () -> {
            opened.countDown();
            try {
                released.await();
            } catch (InterruptedException ex) {
                throw new IOException(ex);
            }
            read.countDown();
            return TestFonts.open(TestFonts.JAPANESE);
        });
        SmoothFont font = SmoothFont.builder(this.environment.file(TestFonts.BASE), slow).build(this.environment);
        GlyphLayout pending = TestFonts.layout(font, "a日b");
        assertTrue(opened.await(10L, TimeUnit.SECONDS));
        assertEquals(2, pending.glyphCount);
        assertEquals(0, pending.minecraftRuns.length);
        assertEquals(1.0F, pending.carets[2] - pending.carets[1], TOLERANCE);
        int revision = SmoothFont.getRevision();
        released.countDown();
        assertTrue(read.await(10L, TimeUnit.SECONDS));
        // The game runs these tasks in every frame
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);
        while ((TestFonts.layout(font, "a日b").glyphCount < 3) && (System.nanoTime() < deadline)) {
            ClientExecutor.INSTANCE.runTasks();
            Thread.onSpinWait();
        }
        assertNotEquals(revision, SmoothFont.getRevision());
        assertEquals(3, TestFonts.layout(font, "a日b").glyphCount);
    }

    @Test
    void foldersCanContainTheFiles(@TempDir Path folder) throws Exception {
        // Files don't have to be what their names say
        Files.write(folder.resolve("b.TTF"), TestFonts.read(TestFonts.MATERIAL_ICONS));
        Files.write(folder.resolve("a.woff2"), TestFonts.read(TestFonts.BASE));
        Files.writeString(folder.resolve("license.txt"), "");
        assertEquals(List.of(FontFile.of(folder.resolve("a.woff2")), FontFile.of(folder.resolve("b.TTF"))), FontFile.findAll(folder));
        SmoothFont font = SmoothFont.builder(() -> FontFile.findAll(folder)).backgroundLoading(false).build(this.environment);
        assertEquals(1, TestFonts.layout(font, "\uE88A").glyphFaces[0]);
        assertTrue(SmoothFont.builder(() -> FontFile.findAll(folder.resolve("missing"))).build(this.environment).isMinecraftFont());
    }

    @Test
    void theLanguageDecidesWhichFileComesFirst() {
        FontFile base = this.environment.file(TestFonts.BASE);
        FontFile japanese = this.environment.file(TestFonts.JAPANESE);
        SmoothFont font = SmoothFont.builder(base, japanese).language("JA_jp", japanese).backgroundLoading(false).build(this.environment);
        assertEquals(0, TestFonts.layout(font, "a").glyphFaces[0]);
        this.environment.language = "ja_jp";
        font.updateLanguage();
        FontLifecycle.invalidateLayouts();
        assertEquals(1, TestFonts.layout(font, "a").glyphFaces[0]);
        assertEquals(0, TestFonts.layout(font, "अ").glyphFaces[0]);
    }

    @Test
    void fontsCanHaveManyFiles() {
        // The last file is the only one that is allowed to have the character
        FontFile[] fallbacks = new FontFile[200];
        Arrays.setAll(fallbacks, i -> FontFile.of("other_" + i, () -> TestFonts.open(TestFonts.BASE)).onlyFor());
        fallbacks[fallbacks.length - 1] = this.environment.file(TestFonts.JAPANESE);
        SmoothFont font = SmoothFont.builder(this.environment.file(TestFonts.BASE), fallbacks).backgroundLoading(false).build(this.environment);
        GlyphLayout layout = TestFonts.layout(font, "日");
        assertEquals(200, layout.glyphFaces[0] & 0xFF);
        FontFamily family = font.family();
        assertNotNull(family);
        assertNotNull(family.face(200));
    }

    @Test
    void unusedFontsGetUnloaded() {
        SmoothFont font = TestFonts.font(this.environment, builder -> builder, TestFonts.BASE);
        SmoothText text = SmoothText.of(font, "Hello", TextSettings.DEFAULT);
        float width = text.getWidth();
        FontFamily family = font.family();
        assertNotNull(family);
        family.atlas().anyPage(FontLifecycle.frameNanos());
        long now = FontLifecycle.frameNanos();
        FontLifecycle.cleanUp(now + (FontLifecycle.UNLOADED_AFTER_NANOS / 2L));
        assertEquals(1, this.environment.loadsOf(TestFonts.BASE));
        FontLifecycle.cleanUp(now + FontLifecycle.UNLOADED_AFTER_NANOS + 1L);
        assertTrue(this.environment.textures.stream().allMatch(texture -> texture.closed));
        assertEquals(width, text.getWidth());
        assertEquals(2, this.environment.loadsOf(TestFonts.BASE), "it comes back as soon as something needs it");
    }

    @Test
    void correctionsGrowWithTheText() {
        SmoothFont normal = TestFonts.font(TestFonts.BASE);
        SmoothFont changed = TestFonts.font(this.environment, builder -> builder.baseSize(20.0F).lineHeightOffset(-4.0F).yOffset(-3.0F), TestFonts.BASE);
        assertEquals(normal.getLineHeight(40.0F) - 8.0F, changed.getLineHeight(40.0F), TOLERANCE);
        assertEquals(normal.getBaseline(40.0F) - 6.0F, changed.getBaseline(40.0F), TOLERANCE);
        assertEquals(normal.getAscent(40.0F), changed.getAscent(40.0F), TOLERANCE);
        assertEquals(30.0F, TestFonts.font(this.environment, builder -> builder.baseSize(20.0F).lineHeight(15.0F), TestFonts.BASE).getLineHeight(40.0F), TOLERANCE);
    }

    /**
     * Text with multiple lines would run into each other otherwise.
     */
    @Test
    void linesHaveSpaceForAllLetters() {
        SmoothFont font = SmoothFont.builder(this.environment.notoSans().base()).fallbackToNotoSans().backgroundLoading(false).build(this.environment);
        FontFamily family = font.family();
        assertNotNull(family);
        for (String text : List.of("Ấ", "gjpqy", "ọ", "अ", "日", "한", "語")) {
            GlyphLayout layout = TestFonts.layout(font, text);
            LoadedFace face = family.face(layout.glyphFaces[0]);
            assertNotNull(face);
            Rectangle2D bounds = face.font().deriveFont(SIZE).createGlyphVector(LoadedFace.RENDER_CONTEXT, text).getVisualBounds();
            assertTrue((font.getBaseline(SIZE) + bounds.getMinY()) >= 0.0D, text);
            assertTrue((font.getBaseline(SIZE) + bounds.getMaxY()) <= font.getLineHeight(SIZE), text);
        }
    }

    @Test
    void linesBelowAndThroughTextNeverLookLikeTheOtherOne() {
        // The icons don't say where the lines should be, so both would be on the baseline
        for (String file : List.of(TestFonts.BASE, TestFonts.MATERIAL_ICONS)) {
            SmoothFont font = TestFonts.font(file);
            for (float size : new float[]{5.0F, 10.0F, 40.0F}) {
                assertTrue(font.getUnderlineOffset(size) >= font.getUnderlineThickness(size), file);
                float strikethrough = -font.getStrikethroughOffset(size) - (font.metrics().strikethroughThickness() * (size / font.getBaseSize()) / 2.0F);
                assertTrue((strikethrough > (font.getXHeight(size) * 0.3F)) && (strikethrough < (font.getXHeight(size) * 0.7F)), file);
            }
        }
        // Higher lines don't change the letters, so the lines have to stay where they are too
        SmoothFont highLines = TestFonts.font(this.environment, builder -> builder.lineHeight(100.0F), TestFonts.BASE);
        assertEquals(TestFonts.font(TestFonts.BASE).getStrikethroughOffset(SIZE), highLines.getStrikethroughOffset(SIZE), TOLERANCE);
    }

    /**
     * The pictures of emojis are in memory twice after drawing them, because the atlas has them too.
     */
    @Test
    void unusedPicturesGetRemovedFromMemory() {
        SmoothFont font = TestFonts.font(this.environment, builder -> builder, TestFonts.BASE, TestFonts.COLOR_EMOJI);
        GlyphLayout layout = TestFonts.layout(font, "😀");
        FontFamily family = font.family();
        LoadedFace face = family.face(layout.glyphFaces[0]);
        assertFalse(GlyphRasterizer.rasterizeColored(face, layout.glyphs[0], 20.0F, 7.0F).isEmpty());
        family.cleanUp(0L);
        family.cleanUp(ColorGlyphCache.KEPT_NANOS);
        assertEquals(1, face.colorGlyphs().size());
        family.cleanUp(ColorGlyphCache.KEPT_NANOS + 1L);
        assertEquals(0, face.colorGlyphs().size());
    }

    @Test
    void everyMaterialIconExists() {
        FontFamily family = TestFonts.font(TestFonts.MATERIAL_ICONS).family();
        assertNotNull(family);
        List<String> missing = MaterialIcons.values().stream().filter(icon -> family.findIcon(icon.getCodepoint()) == null).map(Icon::getName).toList();
        assertEquals(List.of(), missing);
        assertNull(family.findIcon(0x10FFFD));
    }

    @Test
    void iconsAreTextInTheirOwnFont() {
        Component icon = MaterialIcons.HOME.toComponent().append(" Home");
        TextContent content = new TextContent(8).reset(LayoutOptions.MULTILINE, TextOrder.VISUAL);
        icon.getVisualOrderText().accept(content);
        assertEquals(MaterialIcons.HOME.getCodepoint(), content.codepoint(0));
        assertNotNull(content.font(0));
        assertEquals(MaterialIcons.FONT.getFont(), StyleFonts.get(content.font(0)));
        assertNull(content.font(1), "the text behind the icon has the normal font");
    }

}
