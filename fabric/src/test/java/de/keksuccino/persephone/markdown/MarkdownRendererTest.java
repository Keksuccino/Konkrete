package de.keksuccino.persephone.markdown;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.markdown.style.MarkdownLook;
import de.keksuccino.persephone.markdown.style.MarkdownTheme;
import de.keksuccino.persephone.rendering.DrawableColor;
import de.keksuccino.persephone.rendering.font.SmoothFont;
import de.keksuccino.persephone.rendering.font.SmoothFonts;
import de.keksuccino.persephone.rendering.widget.NavigableWidget;
import de.keksuccino.persephone.text.TextCase;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownRendererTest {

    private static final String DOCUMENT = "# Head\n- **item** `code`\n\n[link](https://example.com) text";

    private final MarkdownTestFont font = new MarkdownTestFont();
    private final MarkdownRenderer renderer = this.font.renderer(DOCUMENT, 200);
    private final List<String> events = new ArrayList<>();

    private void frame() {
        this.renderer.refresh(true);
    }

    /**
     * Does what rendering does with the mouse.
     */
    private void frame(double mouseX, double mouseY) {
        this.frame();
        this.renderer.layout.updateVisibleLines();
        for (int i = this.renderer.layout.firstVisibleLine; i < this.renderer.layout.visibleLinesEnd; i++) {
            MarkdownTextLine line = this.renderer.lines.get(i);
            line.positionFragments();
            this.renderer.interactions.updateHovered(line.fragments, (int) mouseX, (int) mouseY);
        }
        this.renderer.interactions.updateHoverEvents();
    }

    private void recordEvents() {
        this.renderer.setEventHandler(new MarkdownEventHandler() {
            @Override
            public void onLinkClicked(@NotNull String link) {
                MarkdownRendererTest.this.events.add("link " + link);
            }

            @Override
            public void onTextClicked(@NotNull String eventId) {
                MarkdownRendererTest.this.events.add("click " + eventId);
            }

            @Override
            public void onTextHovered(@NotNull String eventId) {
                MarkdownRendererTest.this.events.add("hover " + eventId);
            }
        });
    }

    private boolean click(double x, double y, int button) {
        return this.renderer.mouseClicked(new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0)), false);
    }

    // ---------------------------------------- Work per Frame ----------------------------------------

    static List<Consumer<MarkdownRenderer>> changesThatOnlyDraw() {
        return List.of(renderer -> { }, renderer -> renderer.setText(new String(DOCUMENT)), renderer -> renderer.setWidth(200), renderer -> renderer.setPosition(5, 5), renderer -> renderer.setOpacity(0.5F), renderer -> renderer.setVisibleVerticalRange(5, 10), renderer -> renderer.getStyle().textColor.set(DrawableColor.WHITE), renderer -> renderer.getStyle().hyperlinkColor.set(DrawableColor.WHITE), renderer -> renderer.setExtensions(MarkdownExtensions.NONE), renderer -> renderer.setTextCase(null));
    }

    static List<Consumer<MarkdownRenderer>> changesOfTheLayout() {
        return List.of(renderer -> renderer.setWidth(50), renderer -> renderer.setTextScale(2), renderer -> renderer.setLineWrapping(false), renderer -> renderer.getStyle().lineSpacing.set(7), renderer -> renderer.getStyle().headline(1).scale.set(3));
    }

    static List<Consumer<MarkdownRenderer>> changesOfTheFragments() {
        return List.of(renderer -> renderer.setText("other"), renderer -> renderer.setText(() -> "other"), renderer -> renderer.setMarkdownEnabled(false), renderer -> renderer.setExtensions(MarkdownExtensions.ALL), renderer -> renderer.setTextCase(TextCase.UPPER), renderer -> renderer.setFont(new MarkdownTestFont()), renderer -> renderer.applyLook(MarkdownLook.PIXEL), renderer -> renderer.getStyle().quoteItalic.set(true));
    }

    @ParameterizedTest
    @MethodSource("changesThatOnlyDraw")
    void drawingChangesKeepTheLines(Consumer<MarkdownRenderer> change) {
        this.frame();
        MarkdownTextLine line = this.renderer.lines.getFirst();
        change.accept(this.renderer);
        this.frame();
        assertSame(line, this.renderer.lines.getFirst());
    }

    @ParameterizedTest
    @MethodSource("changesOfTheLayout")
    void layoutChangesKeepTheFragments(Consumer<MarkdownRenderer> change) {
        this.frame();
        MarkdownTextFragment fragment = this.renderer.fragments.getFirst();
        MarkdownTextLine line = this.renderer.lines.getFirst();
        change.accept(this.renderer);
        this.renderer.getHeight();
        assertNotSame(line, this.renderer.lines.getFirst());
        assertSame(fragment, this.renderer.fragments.getFirst());
    }

    @ParameterizedTest
    @MethodSource("changesOfTheFragments")
    void otherChangesParseAgain(Consumer<MarkdownRenderer> change) {
        this.frame();
        MarkdownTextFragment fragment = this.renderer.fragments.getFirst();
        change.accept(this.renderer);
        this.frame();
        assertNotSame(fragment, this.renderer.fragments.getFirst());
    }

    @Test
    void clicksNeverTakeTheFocusFromOtherWidgets() {
        NavigableWidget widget = this.renderer;
        assertFalse(widget.isFocusable());
        assertFalse(widget.isNavigable());
    }

    @Test
    void onlyNewWordsGetMeasured() {
        this.renderer.setText("one two **three** one");
        this.frame();
        this.font.measuredTexts.clear();
        this.renderer.setText("one two **three** four **two** one");
        this.frame();
        // Every layout measures a space
        assertEquals(List.of("four ", "two ", " "), this.font.measuredTexts);
    }

    @Test
    void componentsOnlyGetBuiltAgainWhenTheyLookDifferent() {
        this.frame();
        MarkdownTextFragment link = this.renderer.fragments.stream().filter(fragment -> fragment.link != null).findFirst().orElseThrow();
        Component component = link.getRenderComponent();
        assertSame(component, link.getRenderComponent());
        this.renderer.getStyle().hyperlinkColor.set(new DrawableColor(0xFF123456));
        assertNotSame(component, link.getRenderComponent());
        assertEquals(0x123456, link.getRenderComponent().getStyle().getColor().getValue() & 0xFFFFFF);
    }

    // ---------------------------------------- Fonts ----------------------------------------

    /**
     * Files of smooth fonts load in the background, and all of their characters are empty until then.
     */
    @Test
    void fontThatFinishedLoadingGetsMeasuredAgain() {
        this.renderer.setText("word word");
        this.font.characterWidth = 0;
        this.frame();
        assertEquals(4, this.renderer.getContentWidth());
        this.font.characterWidth = 6;
        this.font.revision++;
        // Also without a new frame
        assertEquals(4 + (9 * 6), this.renderer.getContentWidth());
        this.font.characterWidth = 7;
        this.font.revision++;
        this.frame();
        assertEquals(4 + (9 * 7), this.renderer.getContentWidth());
    }

    @Test
    void smoothFontsTellWhenTheyChanged() {
        MarkdownFont smooth = MarkdownFont.smooth(SmoothFonts.NOTO_SANS, 10.0F);
        assertEquals(SmoothFont.getRevision(), smooth.getRevision());
        // Suppliers can create a new object in every frame
        assertEquals(smooth, MarkdownFont.smooth(SmoothFonts.NOTO_SANS, 10.0F));
        assertNotEquals(smooth, MarkdownFont.smooth(SmoothFonts.NOTO_SANS, 11.0F));
        assertEquals(MarkdownFont.minecraft(), MarkdownFont.minecraft());
    }

    // ---------------------------------------- Mouse ----------------------------------------

    @Test
    void onlyLinksAndClickEventsTakeClicks() {
        this.recordEvents();
        this.renderer.setText("aa [link](x) [event](click:id) [hover](hover:tip)\n| [cell](y) |\n|---|").setPosition(100, 50);
        this.frame(0, 0);
        double y = 50 + 2 + 4;
        assertFalse(this.click(103, y, InputConstants.MOUSE_BUTTON_LEFT));
        assertTrue(this.renderer.isMouseOver(122, y));
        assertFalse(this.click(122, y, InputConstants.MOUSE_BUTTON_RIGHT));
        assertTrue(this.click(122, y, InputConstants.MOUSE_BUTTON_LEFT));
        assertTrue(this.click(152, y, InputConstants.MOUSE_BUTTON_LEFT));
        assertFalse(this.click(190, y, InputConstants.MOUSE_BUTTON_LEFT));
        MarkdownTextFragment cell = this.renderer.fragments.stream().filter(fragment -> fragment.table != null).findFirst().orElseThrow().table.rows.getFirst().cells.getFirst().fragments.stream().filter(fragment -> !fragment.text.isEmpty()).findFirst().orElseThrow();
        assertTrue(this.click(cell.x + 1, cell.y + 1, InputConstants.MOUSE_BUTTON_LEFT));
        assertEquals(List.of("link x", "click id", "link y"), this.events);
        this.renderer.setVisibleVerticalRange(0, 49);
        assertFalse(this.renderer.isClickableAt(122, y));
    }

    @Test
    void hoverEventsFireOnceUntilTheMouseLeaves() {
        this.recordEvents();
        this.renderer.setText("[one two](hover:a) [b](hover:b) [c](hover:a)");
        this.frame(5, 5);
        this.frame(30, 5);
        // The text changes while the mouse is over it, like with placeholders
        this.renderer.setText("[one two](hover:a) [b](hover:b) [c](hover:a) new");
        this.frame(30, 5);
        // Another text with the same ID
        this.frame(2 + (10 * 6) + 1, 5);
        this.frame(2 + (8 * 6) + 1, 5);
        this.frame(0, 100);
        this.frame(5, 5);
        assertEquals(List.of("hover a", "hover b", "hover a"), this.events);
    }

    @Test
    void linksAreHoveredAsAWholeUntilTheyAreGone() {
        this.renderer.setText("[一二三四五六](x) text").setWidth(34);
        this.frame(5, 5);
        MarkdownLink link = this.renderer.fragments.stream().filter(fragment -> fragment.link != null).findFirst().orElseThrow().link;
        assertTrue(link.isHovered());
        // The layout splits the text into other pieces
        this.renderer.setWidth(100);
        this.frame(0, 100);
        assertFalse(link.isHovered());
        this.frame(5, 5);
        this.renderer.setVisibleVerticalRange(100, 200);
        this.frame(5, 5);
        assertFalse(link.isHovered());
        this.renderer.setVisibleVerticalRange(0, 200);
        this.frame(5, 5);
        this.renderer.resetHovered();
        assertFalse(link.isHovered());
    }

    // ---------------------------------------- Style ----------------------------------------

    @Test
    void neutralLookFollowsTheTheme() {
        int[] color = {0xFF102030};
        this.renderer.applyLook(MarkdownLook.NEUTRAL).getStyle().setTheme(new MarkdownTheme() {
            @Override
            public int textColor() {
                return color[0];
            }
        });
        this.frame();
        assertEquals(0xFF102030, this.renderer.getStyle().textColor.argb());
        color[0] = 0xFF405060;
        this.frame();
        assertEquals(0xFF405060, this.renderer.getStyle().textColor.argb());
        // Tints of the color keep their own opacity
        assertEquals(0x405060, this.renderer.getStyle().quoteBarColor.argb() & 0xFFFFFF);
        assertNotEquals(0xFF, this.renderer.getStyle().quoteBarColor.argb() >>> 24);
        this.renderer.getStyle().textColor.set(DrawableColor.WHITE);
        color[0] = 0xFF000000;
        this.frame();
        assertEquals(DrawableColor.WHITE, this.renderer.getStyle().textColor.get());
    }

    /**
     * Saved styles contain these keys and values, so they can never change.
     */
    @Test
    void optionsCanGetSavedByTheirKeys() {
        List<String> keys = this.renderer.getStyle().getOptions().stream().map(option -> option.getKey()).toList();
        assertEquals(keys.size(), keys.stream().distinct().count());
        assertTrue(keys.stream().allMatch(key -> key.matches("[a-z0-9_]+")));
        assertTrue(keys.containsAll(List.of("text_color", "padding", "headline_1_scale", "headline_3_decoration_color", "list_level_2_marker_shape", "list_number_gap", "hyperlink_color", "code_font", "quote_bar_color", "callout_note_color", "callout_caution_background_color", "table_grid", "image_caption", "separator_style")));
        this.renderer.applyLook(MarkdownLook.PIXEL);
        for (String key : keys) assertEquals(this.renderer.getStyle().getOption(key).getLookValue(MarkdownLook.PIXEL), this.renderer.getStyle().getOption(key).getValue(), key);
    }

    @Test
    void invalidSizesGetIgnored() {
        this.renderer.getStyle().padding.set(-5.0F);
        assertEquals(2.0F, this.renderer.getStyle().padding.get());
        this.renderer.getStyle().padding.set(Float.NaN);
        assertEquals(2.0F, this.renderer.getStyle().padding.get());
        assertThrows(NullPointerException.class, () -> this.renderer.getStyle().textColor.set(null));
        this.renderer.getStyle().boldTextColor.set(null);
        assertNull(this.renderer.getStyle().boldTextColor.get());
    }

    @Test
    void codeKeepsTheTextFontForCharactersItsFontDoesNotHave() {
        this.renderer.applyLook(MarkdownLook.PIXEL).setText("`ab字c`");
        this.frame();
        Component component = this.renderer.fragments.stream().filter(fragment -> fragment.code != null).findFirst().orElseThrow().getRenderComponent();
        List<String> parts = new ArrayList<>();
        for (Component part : component.getSiblings()) parts.add(part.getString() + ((part.getStyle().getFont().equals(component.getStyle().getFont())) ? "" : "*"));
        assertEquals(List.of("ab*", "字", "c*"), parts);
    }

    @Test
    void codeBlocksCanPutCharactersIntoCells() {
        this.renderer.getStyle().codeBlockFixedWidth.set(true);
        this.renderer.getStyle().codeBlockCellWidth.set(8.0F);
        this.renderer.setText("```\na 字b\n```");
        this.frame();
        assertEquals(16.0F, this.renderer.fragments.getFirst().unscaledTextWidth);
        for (MarkdownTextFragment fragment : this.renderer.fragments) fragment.getFixedWidthText().render(null, this.renderer, 0xFFFFFFFF);
        // The ideograph is wider than its cell, and the letters are narrower
        assertEquals(List.of("a@1.0", "字@0.0", "b@9.0"), this.font.drawnTexts);
    }

    @Test
    void fontsWithDifferentWidthsOnlyUseCellsIfTheirWidthIsSet() {
        this.renderer.getStyle().codeBlockFixedWidth.set(true);
        this.renderer.setText("```\ncode\n```");
        this.frame();
        assertTrue(this.renderer.fragments.getFirst().hasFixedWidthCells());
        this.font.extraWidthOfM = 4;
        this.font.revision++;
        this.frame();
        MarkdownTextFragment fragment = this.renderer.fragments.getFirst();
        assertFalse(fragment.hasFixedWidthCells());
        assertEquals(4.0F * this.font.characterWidth, fragment.unscaledTextWidth);
        this.renderer.getStyle().codeBlockCellWidth.set(8.0F);
        this.frame();
        assertEquals(32.0F, this.renderer.fragments.getFirst().unscaledTextWidth);
    }

}
