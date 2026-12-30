package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.vtt.css.StyleRule.Declaration;
import de.keksuccino.persephone.media.subtitle.vtt.css.StyleRule.Target;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttCue;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds out how all elements of a cue look (section 7.4 and 8.2 of the WebVTT specification). Three things decide it, and the later ones win:
 * <ol>
 *     <li>The normal look of cues, and what tags like {@code <b>} and {@code <i>} stand for.</li>
 *     <li>The classes that every file can use without a style sheet, like {@code yellow} and {@code bg_blue}.</li>
 *     <li>The style sheet. If several rules set the same property of an element, the last one wins, as long as no other one is marked as important. Which selector is more precise doesn't matter: for CSS, everything in the brackets of
 *     {@code ::cue(...)} is part of the same pseudo-element.</li>
 * </ol>
 */
public final class StyleResolver {

    /** The background that cues, regions and the small text of rubies have in browsers. */
    private static final CssColor BOX_COLOR = CssColor.of(0xCC000000);
    private static final int BOLD = 700;
    /** The size of the small text of a ruby. */
    private static final double RUBY_TEXT_SIZE = 0.5;

    private final StyleSheet styleSheet;
    private final Viewport viewport;
    private final NormalStyle normal;
    private final NodeMatcher.Context context = new NodeMatcher.Context();

    /**
     * @param normal How text looks that no style sheet changes.
     */
    public StyleResolver(@NotNull StyleSheet styleSheet, @NotNull Viewport viewport, @NotNull NormalStyle normal) {
        this.styleSheet = styleSheet;
        this.viewport = viewport;
        this.normal = normal;
    }

    /**
     * Has to happen before every frame. The style sheet of a broken file can have so many rules that applying them to all cues of a frame would take minutes, so everything that comes after a certain time stays without a style.
     */
    public void nextFrame() {
        this.context.resetSteps();
    }

    /**
     * How text looks that no style sheet changes.
     */
    @NotNull
    public CueStyle getNormal() {
        return this.normal.text();
    }

    /**
     * How a region itself looks. The cues in it need the result.
     */
    @NotNull
    public CueStyle resolve(@NotNull VttRegion region) {
        CueStyle style = this.createStyle(this.normal.text());
        if (this.normal.hasBoxes()) style.backgroundColor = BOX_COLOR;
        List<Declaration> declarations = new ArrayList<>();
        for (StyleRule rule : this.styleSheet.getRules()) {
            for (Target target : rule.targets()) {
                if (!target.region() || ((target.regionId() != null) && !target.regionId().equals(region.id()))) continue;
                declarations.addAll(rule.declarations());
                break;
            }
        }
        this.apply(declarations, style, this.normal.text());
        return style;
    }

    /**
     * How everything in a cue looks at a certain time.
     *
     * @param region The style of its region. NULL if it isn't in one.
     * @param time In milliseconds of the video. It never changes anything that can move the text.
     * @return A style for every {@link CueNode#getIndex()}. The background of the first one belongs to the text of the cue, not to its whole area.
     */
    @NotNull
    public CueStyle @NotNull [] resolve(@NotNull VttCue cue, @Nullable CueStyle region, long time) {
        List<CueStyle> styles = new ArrayList<>();
        this.context.setCue(cue.getId(), cue.toTextTime(time));
        this.resolve(cue.getRoot(), (region != null) ? region : this.normal.text(), styles);
        return styles.toArray(new CueStyle[0]);
    }

    /**
     * @param styles Gets the style of the node and the ones of all elements in it, in the order of their numbers.
     */
    private void resolve(@NotNull CueNode node, @NotNull CueStyle parent, @NotNull List<CueStyle> styles) {
        CueStyle style = this.createStyle(parent);
        this.applyTag(node, style);
        applyClasses(node, style);
        this.apply(this.findDeclarations(node), style, parent);
        styles.add(style);
        for (CueNode child : node.getChildren()) {
            if (child.isElement()) this.resolve(child, style, styles);
        }
    }

    @NotNull
    private CueStyle createStyle(@NotNull CueStyle parent) {
        CueStyle style = new CueStyle();
        style.inheritFrom(parent);
        style.reset();
        return style;
    }

    private void applyTag(@NotNull CueNode node, @NotNull CueStyle style) {
        switch (node.getType()) {
            case ROOT -> {
                if (this.normal.hasBoxes()) style.backgroundColor = BOX_COLOR;
            }
            case BOLD -> style.fontWeight = BOLD;
            case ITALIC -> style.italic = true;
            case UNDERLINE -> style.decorationLines = CueStyle.UNDERLINE;
            case RUBY_TEXT -> {
                if (this.normal.hasBoxes()) style.backgroundColor = BOX_COLOR;
                style.fontSize *= RUBY_TEXT_SIZE;
                style.lineHeight = Double.NaN;
            }
            default -> {
            }
        }
    }

    /**
     * The colors that work without a style sheet (section 5 of the specification). The last one of each kind wins.
     */
    private static void applyClasses(@NotNull CueNode node, @NotNull CueStyle style) {
        for (String name : node.getClasses()) {
            boolean background = name.startsWith("bg_");
            int color = getClassColor(background ? name.substring(3) : name);
            if (color == 0) continue;
            if (background) {
                style.backgroundColor = CssColor.of(color);
            } else {
                style.color = color;
            }
        }
    }

    /**
     * @return 0xAARRGGBB. 0 if the class has no color.
     */
    private static int getClassColor(@NotNull String name) {
        return switch (name) {
            case "white" -> 0xFFFFFFFF;
            case "lime" -> 0xFF00FF00;
            case "cyan" -> 0xFF00FFFF;
            case "red" -> 0xFFFF0000;
            case "yellow" -> 0xFFFFFF00;
            case "magenta" -> 0xFFFF00FF;
            case "blue" -> 0xFF0000FF;
            case "black" -> 0xFF000000;
            default -> 0;
        };
    }

    @NotNull
    private List<Declaration> findDeclarations(@NotNull CueNode node) {
        List<Declaration> declarations = List.of();
        for (StyleRule rule : this.styleSheet.getRules()) {
            boolean matches = false;
            // A property that moves something needs a selector that doesn't depend on the time
            boolean matchesAlways = false;
            for (Target target : rule.targets()) {
                if (!this.context.countStep()) return declarations;
                if (target.region() || (target.usesTime() && matches) || !target.matcher().matches(node, this.context)) continue;
                matches = true;
                matchesAlways |= !target.usesTime();
                if (matchesAlways) break;
            }
            if (!matches) continue;
            // Applying them takes time too
            if (!this.context.countSteps(rule.declarations().size())) return declarations;
            if (declarations.isEmpty()) declarations = new ArrayList<>();
            for (Declaration declaration : rule.declarations()) {
                if (matchesAlways || !declaration.affectsLayout()) declarations.add(declaration);
            }
        }
        return declarations;
    }

    /**
     * @param declarations In the order of the style sheet.
     */
    private void apply(@NotNull List<Declaration> declarations, @NotNull CueStyle style, @NotNull CueStyle parent) {
        if (declarations.isEmpty()) return;
        CueStyle original = style.copy();
        StyleChange.Context context = new StyleChange.Context(this.viewport, parent, original, style.fontSize);
        // The size of the font first, because other values depend on it
        for (int pass = 0; pass < 2; pass++) {
            for (Declaration declaration : declarations) {
                if (declaration.setsFontSize() && (declaration.important() == (pass == 1))) declaration.change().apply(style, context);
            }
        }
        double fontSize = style.fontSize;
        context = new StyleChange.Context(this.viewport, parent, original, fontSize);
        for (int pass = 0; pass < 2; pass++) {
            for (Declaration declaration : declarations) {
                if (declaration.important() == (pass == 1)) declaration.change().apply(style, context);
            }
        }
        style.fontSize = fontSize;
    }

}
