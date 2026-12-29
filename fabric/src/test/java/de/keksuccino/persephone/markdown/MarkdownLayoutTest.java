package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.style.MarkdownBlankLineMode;
import de.keksuccino.persephone.markdown.style.MarkdownCalloutIcons;
import de.keksuccino.persephone.markdown.style.MarkdownLook;
import de.keksuccino.persephone.markdown.style.MarkdownNumberAlignment;
import de.keksuccino.persephone.markdown.style.MarkdownQuoteBarPosition;
import de.keksuccino.persephone.markdown.style.MarkdownTableGrid;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownLayoutTest {

    private static final String TABLE = "| a | bbb |\n|---|---:|\n| cc | d |";

    private final MarkdownTestFont font = new MarkdownTestFont();

    private MarkdownRenderer render(String text, float width) {
        MarkdownRenderer renderer = this.font.renderer(text, width);
        renderer.refresh(true);
        return renderer;
    }

    /**
     * The text of every line, with a {@code |} between the lines.
     */
    private static String lines(MarkdownRenderer renderer) {
        List<String> lines = new ArrayList<>();
        for (MarkdownTextLine line : renderer.lines) {
            StringBuilder text = new StringBuilder();
            for (MarkdownTextFragment fragment : line.fragments) text.append(fragment.text);
            lines.add(text.toString());
        }
        return String.join("|", lines);
    }

    private static MarkdownTextFragment find(MarkdownRenderer renderer, String text) {
        for (MarkdownTextLine line : renderer.lines) {
            for (MarkdownTextFragment fragment : line.fragments) {
                if (fragment.text.contains(text)) return fragment;
            }
        }
        throw new AssertionError("Missing: " + text);
    }

    // ---------------------------------------- Wrapping ----------------------------------------

    /**
     * The text area is 4 pixels smaller than the renderer, letters are 6 pixels wide and ideographs 10.
     */
    static Object[][] wrappedTexts() {
        return new Object[][] {
                {"aaa bbb ccc", 52, "aaa bbb |ccc"},
                // Plain words need space for the space behind them, but words that end a line of the text don't have one
                {"aaa bbb ccc", 51, "aaa |bbb ccc"},
                {"aaaaaaaaaaaa b", 30, "aaaaaaaaaaaa |b"},
                {"aaaaaaaaaaaa \nb", 30, "aaaaaaaaaaaa |b"},
                // Words with several formats stay together
                {"aa **bb**cc dd", 40, "aa |bbcc |dd"},
                {"aa [bb](x)cc dd", 40, "aa |bbcc |dd"},
                {"aaa **bbb**, c", 52, "aaa bbb, |c"},
                {"aaa **bbb**, c", 51, "aaa |bbb, c"},
                {"一二三四五六七八九十一", 104, "一二三四五六七八九十|一"},
                {"abc一二三", 34, "abc一|二三"},
                {"一二三 abc", 34, "一二三 |abc"},
                {"一二、三", 24, "一|二、|三"},
                {"「一」二", 5, "「一」|二"},
                {"一二三", 5, "一|二|三"},
                {"한국어 문장", 34, "한국어 |문장"},
                {"**一二三**四五", 34, "一二三|四五"},
                {"[一二三四五](x)", 34, "一二三|四五"},
                {"`一二三`四", 34, "一二|三四"},
                {"```\naaa bbb 一二三\n```", 30, "aaa bbb 一二三"}
        };
    }

    @ParameterizedTest
    @MethodSource("wrappedTexts")
    void wrapsLines(String text, int width, String expected) {
        assertEquals(expected, lines(this.render(text, width)));
    }

    @Test
    void canStopWrappingAndStartAgain() {
        MarkdownRenderer renderer = this.render("aaa bbb 一二三四", 30);
        String wrapped = lines(renderer);
        renderer.setLineWrapping(false).refresh(true);
        assertEquals("aaa bbb 一二三四", lines(renderer));
        assertEquals(4 + 48 + 40, renderer.getContentWidth());
        renderer.setLineWrapping(true).refresh(true);
        assertEquals(wrapped, lines(renderer));
    }

    /**
     * Random texts in all looks: nothing gets lost, lines only are too wide if they can't wrap, and every line is below the one before it.
     */
    @Test
    void neverLosesTextAndNeverWastesSpace() {
        String[] pieces = {"word ", "一二三、", "**bold** ", "`code` ", "[link two](x) ", "a", " ", "~~struck一~~", "「字」", "*it*. "};
        Random random = new Random(1L);
        MarkdownRenderer renderer = this.font.renderer("", 0);
        for (int round = 0; round < 1500; round++) {
            StringBuilder text = new StringBuilder("x");
            for (int i = random.nextInt(30); i > 0; i--) text.append(pieces[random.nextInt(pieces.length)]);
            int width = 20 + random.nextInt(200);
            if ((round % 100) == 0) renderer.applyLook(MarkdownLook.values()[(round / 100) % 3]);
            renderer.setText(text.toString()).setWidth(width).refresh(true);
            StringBuilder whole = new StringBuilder();
            for (MarkdownTextFragment fragment : renderer.fragments) whole.append(fragment.getWholeText());
            assertEquals(whole.toString(), lines(renderer).replace("|", ""));
            float bottom = 0.0F;
            for (MarkdownTextLine line : renderer.lines) {
                // Spaces at the end of a line are invisible, so it doesn't matter if they fit
                String lineText = String.join("", line.fragments.stream().map(fragment -> fragment.text).toList());
                int spaces = lineText.length() - lineText.stripTrailing().length();
                boolean fits = (line.lineWidth - (spaces * 6.0F)) <= ((width - (renderer.scaling.padding() * 2)) + 0.01F);
                assertTrue(fits || !canWrap(line), () -> "Width " + width + ": " + text + " -> " + lines(renderer));
                assertTrue(line.offsetY >= (bottom - 0.01F));
                bottom = line.offsetY + line.lineHeight;
            }
        }
    }

    private static boolean canWrap(MarkdownTextLine line) {
        for (int i = 0; i < line.fragments.size(); i++) {
            MarkdownTextFragment fragment = line.fragments.get(i);
            if (MarkdownLineBreaks.hasBreak(fragment.text)) return true;
            boolean last = i == (line.fragments.size() - 1);
            if (!last && !line.fragments.get(i + 1).text.isEmpty() && (fragment.endOfWord || MarkdownLineBreaks.isAllowedBetween(fragment.text, line.fragments.get(i + 1).text))) return true;
        }
        return false;
    }

    // ---------------------------------------- Sizes ----------------------------------------

    @Test
    void emptyTextStillHasTheHeightOfALine() {
        MarkdownRenderer renderer = this.render("", 50);
        assertEquals(50, renderer.getWidth());
        assertEquals(4, renderer.getContentWidth());
        assertEquals(2 + 9 + 2 + 2, renderer.getHeight());
    }

    @Test
    void classicLookKeepsItsSizes() {
        MarkdownRenderer renderer = this.render("# Head\ntext\n- item\n\n> quote\n---\n" + TABLE + "\n```\ncode\n```\nend", 200);
        List<Float> positions = new ArrayList<>();
        for (MarkdownTextLine line : renderer.lines) positions.add(line.offsetY);
        assertEquals(List.of(2.0F, 30.0F, 44.0F, 55.0F, 66.0F, 77.0F, 84.0F, 143.0F, 174.0F), positions);
        assertEquals(187.0F, renderer.getHeight());
    }

    @Test
    void alignedLinesUseTheWidthOfTheRenderer() {
        MarkdownRenderer renderer = this.render("^^^\nmid\n^^^\n|||\nright\n```\ncode\n```\n|||", 100);
        assertEquals(2 + ((96 - 18) / 2.0F), renderer.lines.get(0).layoutOffsetX);
        assertEquals(2 + 96 - 30, renderer.lines.get(1).layoutOffsetX);
        assertEquals(2, renderer.lines.get(2).layoutOffsetX);
    }

    @Test
    void blankLinesCanBeGapsInsteadOfLines() {
        MarkdownRenderer renderer = this.render("a\n\n\n\nb", 100);
        assertEquals(2 + (4 * 11), renderer.lines.getLast().offsetY);
        renderer.getStyle().collapseBlankLines.set(true);
        renderer.refresh(true);
        assertEquals(2 + (2 * 11), renderer.lines.getLast().offsetY);
        renderer.getStyle().blankLineMode.set(MarkdownBlankLineMode.PARAGRAPH_GAP);
        renderer.getStyle().paragraphSpaceAbove.set(5.0F);
        renderer.refresh(true);
        // The space above a paragraph also counts for the first one
        assertEquals(2 + 5 + 9 + 2 + 5, renderer.lines.getLast().offsetY);
    }

    @ParameterizedTest
    @EnumSource(MarkdownTableGrid.class)
    void tablesFitTheirContent(MarkdownTableGrid grid) {
        MarkdownRenderer renderer = this.font.renderer(TABLE, 200);
        renderer.getStyle().tableGrid.set(grid);
        renderer.getStyle().tableHeaderSeparatorThickness.set(3.0F);
        renderer.refresh(true);
        MarkdownTableContext table = renderer.fragments.getFirst().table;
        // There are 4 pixels above a table, and cells have a padding of 8 pixels
        assertEquals(12 + 16, table.columnWidths[0]);
        assertEquals(18 + 16, table.columnWidths[1]);
        MarkdownTextFragment right = table.rows.get(1).cells.get(1).fragments.getFirst();
        float frame = (grid == MarkdownTableGrid.FRAME) ? 1.0F : 0.0F;
        assertEquals(62 + (frame * 2), table.totalWidth);
        assertEquals(2 + frame + 62 - 8 - 6, right.x);
        assertEquals(2 + 4 + frame + (9 + 16) + (frame * 3) + 8, right.y);
        assertEquals((grid == MarkdownTableGrid.FRAME) ? (50 + 2 + 3) : (50 + 3), renderer.lines.getFirst().lineHeight);
    }

    @ParameterizedTest
    @EnumSource(MarkdownQuoteBarPosition.class)
    void quoteBarsNeverTouchTheText(MarkdownQuoteBarPosition position) {
        MarkdownRenderer renderer = this.font.renderer("> left\n\n|||\n> right\n|||\n\n^^^\n> centered\n^^^", 200);
        renderer.getStyle().quoteBarPosition.set(position);
        renderer.refresh(true);
        boolean inside = position == MarkdownQuoteBarPosition.INSIDE;
        MarkdownTextFragment left = find(renderer, "left");
        MarkdownTextFragment right = find(renderer, "right");
        float barWidth = MarkdownQuotePainter.getBarWidth(renderer);
        assertEquals(inside ? 2 : (2 - barWidth), MarkdownQuotePainter.getBarX(left.quote));
        assertEquals(inside ? (198 - barWidth) : 198, MarkdownQuotePainter.getBarX(right.quote));
        assertTrue(left.getTextX() > (MarkdownQuotePainter.getBarX(left.quote) + barWidth));
        assertTrue((right.getTextX() + right.getTextWidth()) < MarkdownQuotePainter.getBarX(right.quote));
        assertFalse(MarkdownQuotePainter.hasBar(find(renderer, "centered").quote));
    }

    @Test
    void numbersEndInFrontOfTheirItemOrStartWhereMarkersDo() {
        MarkdownRenderer renderer = this.font.renderer("1. one\n10. ten ten ten", 60).setExtensions(MarkdownExtensions.ALL);
        renderer.refresh(true);
        assertEquals("one|ten |ten |ten", lines(renderer));
        MarkdownTextLine line = renderer.lines.get(1);
        float gap = renderer.getStyle().listNumberGap.get();
        assertEquals("10.", line.listNumber.getString());
        assertEquals(line.fragments.getFirst().getTextX() - gap - 18, MarkdownListMarkerPainter.getNumberX(line));
        // Wrapped lines have the same indent, but no number
        assertNull(renderer.lines.get(2).listNumber);
        assertEquals(line.fragments.getFirst().getTextX(), renderer.lines.get(2).fragments.getFirst().getTextX());
        renderer.getStyle().listNumberAlignment.set(MarkdownNumberAlignment.LEFT);
        renderer.refresh(true);
        assertEquals(MarkdownListMarkerPainter.getNumberX(renderer.lines.get(0)), MarkdownListMarkerPainter.getNumberX(renderer.lines.get(1)));
    }

    /**
     * Lists that also have added things use another marker for removed ones, like in patch notes.
     */
    @ParameterizedTest
    @ValueSource(strings = {"- X\n+ a", "+ a\n\n\n- X", "+ a\n  - n\n- X", "- o\ntext\n+ a\n- X", "- o\n# h\n+ a\n- X", "> - o\n\n+ a\n- X", "- o\n---\n+ a\n- X", "- o\n| a |\n|---|\n+ a\n- X"})
    void dashesAreRemovedThingsNextToAddedOnes(String text) {
        MarkdownRenderer renderer = this.font.renderer(text, 200).setExtensions(MarkdownExtensions.ALL);
        renderer.refresh(true);
        for (MarkdownTextFragment fragment : renderer.fragments) {
            if (fragment.listMarker == MarkdownListMarker.DASH) assertEquals(fragment.text.equals("X"), MarkdownListMarkerPainter.isRemovedItem(fragment), fragment.text);
        }
    }

    // ---------------------------------------- Decorations ----------------------------------------

    /**
     * Smooth fonts have more space above their letters than below them, and nothing that belongs to the letters is allowed to move up because of that.
     */
    @ParameterizedTest
    @EnumSource(MarkdownLook.class)
    void decorationsFollowTheLettersInsteadOfTheLine(MarkdownLook look) {
        this.font.lineHeight = 17.0F;
        this.font.metrics = new MarkdownFontMetrics(13.0F, 7.0F, 5.0F, 1.5F, 1.0F, 0.0F, false);
        MarkdownRenderer renderer = this.font.renderer("`code`\n- item\n\n> [!NOTE]\n> text\n\n# Head", 200).setExtensions(MarkdownExtensions.ALL).applyLook(look);
        renderer.refresh(true);
        MarkdownTextFragment code = find(renderer, "code");
        assertEquals(code.getTextY() + 6 - renderer.getStyle().inlineCodePaddingTop.get(), MarkdownCodePainter.getInlineTop(code));
        // Letters like "g" have to fit into the background
        assertTrue(MarkdownCodePainter.getInlineBottom(code) >= (code.getTextY() + 17));
        MarkdownTextFragment item = find(renderer, "item");
        float markerSize = renderer.getStyle().listMarkerSize.get();
        assertEquals(item.getTextY() + 13 - 2.5F, MarkdownListMarkerPainter.getMarkerY(item) + (markerSize / 2.0F));
        MarkdownTextFragment callout = renderer.fragments.stream().filter(fragment -> fragment.calloutMarker).findFirst().orElseThrow();
        for (MarkdownCalloutIcons icons : List.of(MarkdownCalloutIcons.PIXEL, MarkdownCalloutIcons.SMOOTH)) {
            renderer.getStyle().calloutIcons.set(icons);
            float iconSize = MarkdownCalloutPainter.getIconSize(renderer);
            assertEquals(callout.getTextY() + 13 - 3.5F, MarkdownCalloutPainter.getIconY(callout) + (iconSize / 2.0F), 0.5F, icons.name());
            assertTrue(iconSize < 10.0F, "about as big as a letter");
        }
    }

    /**
     * Fonts move the letters of every line to whole pixels, so the lines below links have to do the same.
     */
    @Test
    void linksHaveTheSameDistanceToTheirUnderlineInEveryLine() {
        this.font.lineHeight = 13.6F;
        this.font.metrics = new MarkdownFontMetrics(10.7F, 7.0F, 5.0F, 1.0F, 1.0F, 0.0F, false);
        MarkdownRenderer renderer = this.font.renderer("[link](x)\n".repeat(20), 200);
        renderer.scaling.guiScale = () -> 2.0D;
        renderer.refresh(true);
        for (MarkdownTextFragment fragment : renderer.fragments) {
            if (fragment.link == null) continue;
            float letterBottom = Math.round((fragment.getTextY() + 10.7F) * 2.0F) / 2.0F;
            assertEquals(letterBottom + 1.0F, MarkdownLinkPainter.getUnderlineY(fragment), 0.01F);
        }
    }

    // ---------------------------------------- Scaling ----------------------------------------

    @ParameterizedTest
    @ValueSource(floats = {0.0F, -1.0F, Float.NaN, Float.POSITIVE_INFINITY})
    void brokenScalesHideTheText(float scale) {
        MarkdownRenderer renderer = this.font.renderer("# text\n- item `code`\n" + TABLE, 100).setTextScale(scale);
        renderer.refresh(true);
        assertTrue(Float.isFinite(renderer.getWidth()) && Float.isFinite(renderer.getHeight()));
        assertEquals(0.0F, renderer.fragments.getFirst().getTextWidth());
    }

    @Test
    void pixelLookOnlyUsesWholeScreenPixels() {
        MarkdownRenderer renderer = this.font.renderer("^^^\nabc\n^^^\n\ntext", 100.7F).applyLook(MarkdownLook.PIXEL).setTextScale(1.2F).setPosition(3.3F, 4.1F);
        renderer.scaling.guiScale = () -> 3.0D;
        renderer.refresh(true);
        // 1.2 * 3 screen pixels get rounded to 4
        assertEquals(4.0F / 3.0F, renderer.scaling.bodyScale());
        for (MarkdownTextLine line : renderer.lines) {
            assertWhole((renderer.getX() + renderer.scaling.lineOffsetX(line)) * 3.0F);
            assertWhole(line.getRenderY() * 3.0F);
        }
        renderer.scaling.guiScale = () -> 2.0D;
        renderer.refresh(true);
        assertEquals(1.0F, renderer.scaling.bodyScale());
    }

    private static void assertWhole(float value) {
        assertEquals(Math.round(value), value, 0.01F);
    }

    // ---------------------------------------- Visible Lines ----------------------------------------

    @Test
    void findsVisibleLinesWithoutLookingAtAllOfThem() {
        MarkdownRenderer renderer = this.render("line\n".repeat(500), 100).setPosition(0, 10);
        for (float top = -50.0F; top < 5600.0F; top += 37.0F) {
            renderer.setVisibleVerticalRange(top, top + 60.0F);
            renderer.layout.updateVisibleLines();
            for (MarkdownTextLine line : renderer.lines) {
                boolean found = (line.index >= renderer.layout.firstVisibleLine) && (line.index < renderer.layout.visibleLinesEnd);
                assertEquals(renderer.layout.isLineVisible(line), found);
            }
        }
    }

    @Test
    void linePositionsFollowTheTextAsItGotTyped() {
        MarkdownRenderer renderer = this.render("# One\naaa bbb ccc\n```\ncode\n```\n" + TABLE + "\n## Two", 40);
        MarkdownLinePositions positions = renderer.getLinePositions();
        assertEquals(0.0D, positions.find(1));
        assertEquals(positions.find("aaa"), positions.find(2));
        // The line that opens the code shows nothing, so the code is there
        assertEquals(positions.find("code"), positions.find(3));
        // Lines wrap in the middle of what gets searched
        assertEquals(positions.find("aaa"), positions.find("AAA BBB CC"));
        assertTrue(positions.find("bbb c") > positions.find("aaa"));
        assertEquals(positions.find(6), positions.find(8));
        assertEquals(positions.find(9), positions.find(1000));
        assertTrue(Double.isNaN(positions.find("missing")));
        List<Double> headlines = new ArrayList<>();
        positions.forEach(true, headlines::add);
        assertEquals(List.of(positions.find("One"), positions.find("Two")), headlines);
    }

}
