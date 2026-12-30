package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * A text without its tree: every character knows which node it came from. {@link ContentBuilder} makes it.<br><br>
 *
 * Rubies and characters that got combined for vertical text are a single character here, {@link #OBJECT}, because no line can end inside of them and nothing in them changes the order of the text around them.
 */
final class InlineContent {

    /** Stands for an {@link InlineObject}. */
    static final int OBJECT = 0xFFFC;
    static final int LINE_BREAK = '\n';

    int[] characters = new int[32];
    /** The text node of every character. For objects, it's the element that they belong to. */
    CueNode[] nodes = new CueNode[32];
    /** NULL as long as there are no objects. */
    private InlineObject @Nullable [] objects;
    int length;

    void add(int character, @NotNull CueNode node) {
        if (this.length == this.characters.length) {
            this.characters = Arrays.copyOf(this.characters, this.length * 2);
            this.nodes = Arrays.copyOf(this.nodes, this.length * 2);
            if (this.objects != null) this.objects = Arrays.copyOf(this.objects, this.length * 2);
        }
        this.characters[this.length] = character;
        this.nodes[this.length] = node;
        this.length++;
    }

    void addObject(@NotNull InlineObject object, @NotNull CueNode element) {
        this.add(OBJECT, element);
        if (this.objects == null) this.objects = new InlineObject[this.characters.length];
        this.objects[this.length - 1] = object;
    }

    void removeLast() {
        this.length--;
    }

    /**
     * @return NULL if it's a normal character.
     */
    @Nullable
    InlineObject getObject(int index) {
        return (this.objects != null) ? this.objects[index] : null;
    }

    /**
     * The element that decides how a character looks.
     */
    @NotNull
    CueNode getElement(int index) {
        CueNode node = this.nodes[index];
        return node.isElement() ? node : node.getParent();
    }

    /**
     * If the first letter gets read from right to left, so everything in the text goes in this direction.
     */
    boolean isRightToLeft() {
        for (int i = 0; i < this.length; i++) {
            byte direction = Character.getDirectionality(this.characters[i]);
            if (direction == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
            if ((direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT) || (direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC)) return true;
            if (this.characters[i] == LINE_BREAK) return false;
        }
        return false;
    }

}
