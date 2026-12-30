package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.WhiteSpace;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode.Type;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Turns the tree of a cue into one text, and removes the spaces and line breaks that don't count (CSS Text Module Level 3, section 4.1.1).
 */
final class ContentBuilder {

    /** No screen can show more than this. */
    private static final int MAX_LENGTH = 1 << 16;
    /** How many spaces are between two stops of the tabulator. */
    private static final int TAB_SIZE = 8;

    private final CueStyle[] styles;
    private final boolean vertical;
    private final InlineContent content = new InlineContent();
    /** If rubies and combined characters are possible. They can't be inside of each other. */
    private final boolean allowsObjects;
    /** If another space would disappear, because there is one already, or because the line starts here. */
    private boolean afterSpace = true;
    /** If the last character is a space that disappears when a line break follows. */
    private boolean endsWithSpace;
    /** Where the current line of the text starts. */
    private int lineStart;

    private ContentBuilder(@NotNull CueStyle @NotNull [] styles, boolean vertical, boolean allowsObjects) {
        this.styles = styles;
        this.vertical = vertical;
        this.allowsObjects = allowsObjects;
    }

    /**
     * @param styles By {@link CueNode#getIndex()}.
     */
    @NotNull
    static InlineContent build(@NotNull CueNode root, @NotNull CueStyle @NotNull [] styles, boolean vertical) {
        ContentBuilder builder = new ContentBuilder(styles, vertical, true);
        builder.addChildren(root, 0, root.getChildren().size());
        return builder.finish();
    }

    @NotNull
    private InlineContent finish() {
        if (this.endsWithSpace) this.content.removeLast();
        // A line break at the end doesn't start another line
        if ((this.content.length > 0) && (this.content.characters[this.content.length - 1] == InlineContent.LINE_BREAK)) this.content.removeLast();
        return this.content;
    }

    private void addChildren(@NotNull CueNode node, int start, int end) {
        for (int i = start; i < end; i++) {
            CueNode child = node.getChildren().get(i);
            if (child.getType() == Type.TEXT) {
                this.addText(child, this.styles[node.getIndex()]);
            } else if (this.allowsObjects && (child.getType() == Type.RUBY)) {
                this.addRuby(child);
            } else if (child.isElement()) {
                this.addChildren(child, 0, child.getChildren().size());
            }
        }
    }

    private void addText(@NotNull CueNode node, @NotNull CueStyle style) {
        String text = node.getValue();
        if (this.allowsObjects && this.vertical && style.combinesUpright && !text.isBlank()) {
            ContentBuilder builder = new ContentBuilder(this.styles, false, false);
            builder.addCharacters(node, style.whiteSpace);
            this.addObject(new InlineObject(builder.finish(), null, null), node.getParent());
            return;
        }
        this.addCharacters(node, style.whiteSpace);
    }

    private void addObject(@NotNull InlineObject object, @NotNull CueNode element) {
        if (this.content.length == MAX_LENGTH) return;
        this.content.addObject(object, element);
        this.afterSpace = false;
        this.endsWithSpace = false;
    }

    private void addCharacters(@NotNull CueNode node, @NotNull WhiteSpace whiteSpace) {
        String text = node.getValue();
        for (int i = 0; (i < text.length()) && (this.content.length < MAX_LENGTH); ) {
            int character = text.codePointAt(i);
            i += Character.charCount(character);
            if ((character == ' ') || (character == '\t') || (character == '\n')) {
                this.addSpace(character, node, whiteSpace);
            } else if (!Character.isISOControl(character)) {
                boolean broken = (character >= Character.MIN_SURROGATE) && (character <= Character.MAX_SURROGATE);
                this.content.add(broken ? 0xFFFD : character, node);
                this.afterSpace = false;
                this.endsWithSpace = false;
            }
        }
    }

    private void addSpace(int character, @NotNull CueNode node, @NotNull WhiteSpace whiteSpace) {
        if ((character == '\n') && whiteSpace.keepsLineBreaks()) {
            if (this.endsWithSpace) this.content.removeLast();
            this.content.add(InlineContent.LINE_BREAK, node);
            this.afterSpace = true;
            this.endsWithSpace = false;
            this.lineStart = this.content.length;
        } else if (whiteSpace.keepsSpaces()) {
            int count = (character == '\t') ? (TAB_SIZE - ((this.content.length - this.lineStart) % TAB_SIZE)) : 1;
            for (int i = 0; i < count; i++) this.content.add(' ', node);
            this.afterSpace = false;
            this.endsWithSpace = false;
        } else if (!this.afterSpace) {
            this.content.add(' ', node);
            this.afterSpace = true;
            this.endsWithSpace = true;
        }
    }

    /**
     * A ruby can have several parts: every small text belongs to everything between it and the small text before it. What has no small text behind it is normal text.
     */
    private void addRuby(@NotNull CueNode ruby) {
        List<CueNode> children = ruby.getChildren();
        int start = 0;
        for (int i = 0; i < children.size(); i++) {
            if (children.get(i).getType() != Type.RUBY_TEXT) continue;
            InlineContent text = this.buildPart(ruby, start, i);
            InlineContent annotation = this.buildPart(children.get(i), 0, children.get(i).getChildren().size());
            if ((text.length > 0) || (annotation.length > 0)) this.addObject(new InlineObject(text, annotation, children.get(i)), ruby);
            start = i + 1;
        }
        this.addChildren(ruby, start, children.size());
    }

    /**
     * Nothing in a ruby can start a new line.
     */
    @NotNull
    private InlineContent buildPart(@NotNull CueNode node, int start, int end) {
        ContentBuilder builder = new ContentBuilder(this.styles, this.vertical, false);
        builder.addChildren(node, start, end);
        InlineContent part = builder.finish();
        for (int i = 0; i < part.length; i++) {
            if (part.characters[i] == InlineContent.LINE_BREAK) part.characters[i] = ' ';
        }
        return part;
    }

}
