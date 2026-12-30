package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttCue;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttFile;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttRegion;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StyleResolverTest {

    private static final int WHITE = 0xFFFFFFFF;
    private static final int RED = 0xFFFF0000;
    private static final int LIME = 0xFF00FF00;
    private static final int BLUE = 0xFF0000FF;
    /** One pixel of a style sheet is one pixel of the canvas. */
    private static final Viewport VIEWPORT = new Viewport(1280.0, 720.0);

    private static VttCue parseCue(String id, String text) {
        return VttFile.parse(("WEBVTT\n\n" + id + "\n00:00.000 --> 01:00.000\n" + text).getBytes(StandardCharsets.UTF_8), null).getActive(0L).get(0);
    }

    private static CueStyle[] resolve(String css, VttCue cue, long time) {
        return new StyleResolver(new StyleSheet(List.of(css)), VIEWPORT, NormalStyle.ofBrowser(VIEWPORT)).resolve(cue, null, time);
    }

    /**
     * The styles of all elements in the order of the text. The first one is the root.
     */
    private static CueStyle[] resolve(String css, String text) {
        return resolve(css, parseCue("id", text), 0L);
    }

    private static CueStyle resolveRoot(String declarations) {
        return resolve("::cue {" + declarations + "}", "x")[0];
    }

    /**
     * The colors of all elements, with w for white, r for red and so on.
     */
    private static String getColors(String css, String text) {
        StringBuilder colors = new StringBuilder();
        for (CueStyle style : resolve(css, text)) colors.append((style.color == WHITE) ? 'w' : ((style.color == RED) ? 'r' : ((style.color == LIME) ? 'g' : '?')));
        return colors.toString();
    }

    @Test
    void looksLikeInABrowserWithoutAStyleSheet() {
        CueStyle[] styles = resolve("", "<b>a</b><i>b</i><u>c</u><ruby>d<rt>e</rt></ruby>");
        assertEquals(WHITE, styles[0].color);
        assertEquals(0xCC000000, styles[0].backgroundColor.argb());
        assertEquals(36.0, styles[0].fontSize);
        assertEquals(400, styles[0].fontWeight);
        assertEquals(700, styles[1].fontWeight);
        assertEquals(0, styles[1].backgroundColor.argb());
        assertTrue(styles[2].italic);
        assertEquals(CueStyle.UNDERLINE, styles[3].decorationLines);
        assertEquals(18.0, styles[5].fontSize);
        assertEquals(0xCC000000, styles[5].backgroundColor.argb());
    }

    @Test
    void classesHaveColors() {
        CueStyle[] styles = resolve("", "<c.yellow.bg_blue>a</c><c.red.lime>b</c><c.bg_white>c</c><c.pink>d</c>");
        assertEquals(0xFFFFFF00, styles[1].color);
        assertEquals(BLUE, styles[1].backgroundColor.argb());
        assertEquals(LIME, styles[2].color);
        assertEquals(WHITE, styles[3].backgroundColor.argb());
        assertEquals(WHITE, styles[4].color);
        // The style sheet counts more
        assertEquals(RED, resolve("::cue(c) { color: red }", "<c.yellow>a</c>")[1].color);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "::cue|rrr",
            "::cue(*)|rrr",
            "::cue(b)|wrr",
            "::cue(i)|wwr",
            "::cue(u)|www",
            "::cue(.a)|wrr",
            "::cue(b.a.c)|wrr",
            "::cue(b.a.x)|www",
            "::cue(.A)|www",
            "::cue(b i)|wwr",
            "::cue(b > i)|wwr",
            "::cue(i b)|www",
            "::cue(:not(b))|rrr",
            "::cue(:is(i, u))|wwr",
            "::cue(u, i)|wwr",
            "::cue(u,, i)|www",
            "::cue(#id)|rrr",
            "::cue(#other)|www",
            "::cue(b:first-child)|wrr",
            "::cue(i:last-child)|wwr",
            "::cue(:lang(de))|www",
            "video::cue|www",
            "*::cue|rrr",
            "::cue(b)::cue|www",
            "::cue-region|www",
            "::cue(b:hover)|www",
            "p, ::cue|rrr",
            "::unknown, ::cue|www",
            "::CUE|rrr",
    })
    void selectorsFindTheirElements(String selector, String expected) {
        assertEquals(expected, getColors(selector + " { color: red }", "<b.a.c>x<i>y</i></b>"));
    }

    @Test
    void selectorsFindVoicesAndLanguages() {
        String text = "<v Bob>a</v><v.loud Mary Ann>b</v><lang en-US>c<b>d</b></lang>";
        assertEquals("wrwww", getColors("::cue(v[voice=\"Bob\"]) { color: red }", text));
        assertEquals("wwrww", getColors("::cue([voice=\"Mary Ann\"]) { color: red }", text));
        assertEquals("wrrww", getColors("::cue([voice]) { color: red }", text));
        assertEquals("wwrww", getColors("::cue([voice^=Mary]) { color: red }", text));
        assertEquals("wwwrr", getColors("::cue(:lang(en)) { color: red }", text));
        assertEquals("wwwrr", getColors("::cue([lang=en-US]) { color: red }", text));
    }

    @Test
    void theLastRuleWins() {
        // Which selector is more precise doesn't matter inside of the brackets
        assertEquals("wg", getColors("::cue(b.a) { color: red } ::cue(b) { color: lime }", "<b.a>x</b>"));
        assertEquals("wr", getColors("::cue(b) { color: red !important } ::cue(b) { color: lime }", "<b>x</b>"));
        assertEquals("wg", getColors("::cue(b) { color: red; color: lime; color: bogus }", "<b>x</b>"));
        assertEquals("rg", getColors("::cue { color: red } ::cue(b) { color: lime }", "<b>x</b>"));
        assertEquals("rr", getColors("::cue { color: red } ::cue(b) { color: lime; color: inherit }", "<b>x</b>"));
    }

    @Test
    void timesChangeTheLook() {
        VttCue cue = parseCue("", "<b>a</b><00:01.000><b>b</b><00:02.000><b>c</b>");
        String css = "::cue(:past) { color: red; font-size: 100px } ::cue(:future) { color: lime }";
        assertTrue(new StyleSheet(List.of(css)).usesTime());
        assertFalse(new StyleSheet(List.of("::cue(b) { color: red }")).usesTime());
        CueStyle[] styles = resolve(css, cue, 1500L);
        assertEquals(RED, styles[1].color);
        assertEquals(WHITE, styles[2].color);
        assertEquals(LIME, styles[3].color);
        // Text must not move while somebody reads it
        assertEquals(36.0, styles[1].fontSize);
        // The other selector of the rule matches all the time
        assertEquals(100.0, resolve("::cue(:past), ::cue(b) { font-size: 100px }", cue, 0L)[1].fontSize);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '#', value = {
            "50px#50",
            "2em#72",
            "50%#18",
            "10vh#72",
            "10vw#128",
            "18pt#24",
            "calc(1em + 2 * 2px)#40",
            "min(10vh, 20px)#20",
            "clamp(1px, 5px, 3px)#3",
            "medium#16",
            "larger#43.2",
            "-5px#36",
            "5#36",
            "bogus#36",
    })
    void readsFontSizes(String size, double expected) {
        assertEquals(expected, resolveRoot("font-size: " + size).fontSize, 0.001);
    }

    @Test
    void otherSizesDependOnTheFontSize() {
        CueStyle style = resolveRoot("outline: 1em solid; font-size: 20px");
        assertEquals(20.0, style.outlineWidth);
        assertEquals(CssColor.CURRENT, style.outlineColor);
        assertEquals(40.0, resolve("::cue(b) { font-size: 2em }", "<b>x<b>y</b></b>")[1].fontSize / 1.8, 0.001);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "red|FFFF0000",
            "ReBeccaPurple|FF663399",
            "#1234|44112233",
            "#ABC|FFAABBCC",
            "#01020304|04010203",
            "rgb(1, 2, 3)|FF010203",
            "rgba(1, 2, 3, 0.5)|80010203",
            "rgb(100% 0% 50% / 20%)|33FF0080",
            "rgb(300 -5 0)|FFFF0000",
            "hsl(120, 100%, 50%)|FF00FF00",
            "hsl(0.5turn 100% 50%)|FF00FFFF",
            "hwb(0 20% 20%)|FFCC3333",
            "transparent|0",
            "#12345|FFFFFFFF",
            "rgb(1, 2)|FFFFFFFF",
            "notacolor|FFFFFFFF",
    })
    void readsColors(String color, String expected) {
        assertEquals((int) Long.parseLong(expected, 16), resolveRoot("color:" + color).color);
    }

    @Test
    void readsShorthands() {
        CueStyle font = resolveRoot("font: italic 700 40px/1.5 \"My Font\", Some Other Font, sans-serif");
        assertTrue(font.italic);
        assertEquals(700, font.fontWeight);
        assertEquals(40.0, font.fontSize);
        assertEquals(60.0, font.getLineHeight(0.0));
        assertEquals(List.of("My Font", "Some Other Font", SubtitleFonts.ofOptions("Noto Sans")), font.fontFamilies);
        // Without a family, all of it is wrong
        assertFalse(resolveRoot("font: italic 40px").italic);

        CueStyle decoration = resolveRoot("text-decoration: dotted underline line-through red 3px");
        assertEquals(CueStyle.UNDERLINE | CueStyle.LINE_THROUGH, decoration.decorationLines);
        assertEquals(LineStyle.DOTTED, decoration.decorationStyle);
        assertEquals(RED, decoration.decorationColor.argb());
        assertEquals(3.0, decoration.decorationThickness);
        // All lines have to stand next to each other
        assertEquals(0, resolveRoot("text-decoration: underline red line-through").decorationLines);

        assertEquals(BLUE, resolveRoot("background: url(x.png) no-repeat top left / cover blue").backgroundColor.argb());
        assertEquals(0, resolveRoot("background: none").backgroundColor.argb());
        assertEquals(0xCC000000, resolveRoot("background: blue red").backgroundColor.argb());
    }

    @Test
    void readsShadows() {
        List<TextShadow> shadows = resolveRoot("text-shadow: 1px 2px 3px red, lime -1em 0").shadows;
        assertEquals(List.of(new TextShadow(1.0, 2.0, 3.0, CssColor.of(RED)), new TextShadow(-36.0, 0.0, 0.0, CssColor.of(LIME))), shadows);
        assertEquals(List.of(), resolveRoot("text-shadow: 1px").shadows);
        assertEquals(List.of(), resolveRoot("text-shadow: 1px 1px -1px").shadows);
        assertEquals(List.of(), resolve("::cue { text-shadow: 1px 1px } ::cue(b) { text-shadow: none }", "<b>x</b>")[1].shadows);
    }

    @Test
    void readsGradients() {
        Gradient gradient = resolveRoot("background-image: linear-gradient(90deg, red, lime 20% 3em, blue)").backgroundGradient;
        assertEquals(Math.PI / 2.0, gradient.angle(), 1.0E-9);
        assertEquals(4, gradient.stops().size());
        assertEquals(new Gradient.Stop(CssColor.of(LIME), 0.2, 0.0), gradient.stops().get(1));
        assertEquals(new Gradient.Stop(CssColor.of(LIME), 0.0, 108.0), gradient.stops().get(2));
        assertEquals(1, resolveRoot("background: linear-gradient(to top right, red, blue)").backgroundGradient.cornerX());
        for (String wrong : new String[] {"linear-gradient(red)", "linear-gradient(90, red, blue)", "linear-gradient(to left right, red, blue)", "linear-gradient(red, x, blue)", "none"}) {
            assertNull(resolveRoot("background-image: " + wrong).backgroundGradient, wrong);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "::cue { color: red",
            "/* x */ ::cue { /* y } */ color: red; }",
            "::cue { color: red; } }",
            "::cue { foo: bar; color: red; margin: 0 }",
            "::cue { color lime; color: red; ; }",
            "::cue { color: lime { } ; color: red }",
            "@import url(x.css); ::cue { color: red }",
            "@media screen { ::cue { color: red } }",
            "@media print { ::cue { color: lime } } ::cue { color: red }",
            "@font-face { font-family: x } ::cue { color: red }",
            "<!-- ::cue { color: red } -->",
            "foo { ::cue { color: lime } } ::cue { color: red }",
            "::cue { col\\6fr: r\\65 d }",
            "::cue { color: red; font-family: \"unclosed\n; }",
    })
    void survivesBrokenStyleSheets(String css) {
        assertEquals(RED, resolve(css, "x")[0].color);
    }

    @Test
    void regionsHaveTheirOwnRules() {
        StyleResolver resolver = new StyleResolver(new StyleSheet(List.of("::cue-region { color: red; opacity: 0.5 } ::cue-region(#a) { background: blue } ::cue { font-size: 2em }")), VIEWPORT, NormalStyle.ofBrowser(VIEWPORT));
        CueStyle first = resolver.resolve(new VttRegion("a", 100.0, 3, 0.0, 100.0, 0.0, 100.0, false));
        CueStyle second = resolver.resolve(new VttRegion("b", 100.0, 3, 0.0, 100.0, 0.0, 100.0, false));
        assertEquals(BLUE, first.backgroundColor.argb());
        assertEquals(0xCC000000, second.backgroundColor.argb());
        CueStyle cue = resolver.resolve(parseCue("", "x"), first, 0L)[0];
        assertEquals(RED, cue.color);
        assertEquals(1.0, cue.opacity);
        assertEquals(0xCC000000, cue.backgroundColor.argb());
        assertEquals(72.0, cue.fontSize);
    }

    @ParameterizedTest
    @MethodSource
    void hugeStyleSheetsDontBlockEverything(String css) {
        assertTimeoutPreemptively(Duration.ofSeconds(3L), () -> resolve(css, "<b>".repeat(60) + "<b>x</b>".repeat(4000)));
    }

    static List<Named<String>> hugeStyleSheetsDontBlockEverything() {
        return List.of(
                Named.of("depth", "::cue(b b b b b b b b b:not(:lang(x) *)) { color: red } ".repeat(10_000) + ":is(".repeat(30_000)),
                Named.of("alternatives", "::cue(:is(u" + ",u".repeat(300_000) + ")) { color: red }"),
                Named.of("list", "::cue(u" + ",u".repeat(300_000) + ") { color: red }"),
                Named.of("declarations", "::cue(b) { " + "color: red;".repeat(150_000) + "}"));
    }

    @Test
    void longSelectorsAndCalculationsNeedNoStack() {
        // Any number of conditions is fine
        assertEquals("wrw", getColors("::cue(b" + ".a".repeat(30_000) + ") { color: red }", "<b.a>x</b><b>y</b>"));
        assertEquals("wr" + "r".repeat(60), getColors("::cue(b" + ":not(u)".repeat(30_000) + ") { color: red }", "<b>".repeat(61) + "x"));
        // A selector with too many relations and a length with too many numbers get ignored, like everything that isn't valid
        assertEquals("wg", getColors("::cue(b) { color: lime } ::cue(" + "b > ".repeat(30_000) + "b) { color: red }", "<b>x</b>"));
        assertEquals(50.0, resolveRoot("font-size: calc(1px" + " + 1px".repeat(49) + ")").fontSize, 0.001);
        for (String calculation : new String[] {"calc(1px" + " + 1px".repeat(30_000) + ")", "calc(1px" + "*1".repeat(30_000) + ")", "min(1em" + ",1em".repeat(30_000) + ")", "calc(" + "(".repeat(30_000)}) {
            assertEquals(20.0, resolveRoot("font-size: 20px; font-size: " + calculation).fontSize, 0.001);
        }
    }

}
