package de.keksuccino.persephone.rendering.transform;

/**
 * A rectangle in GUI units, see {@link GuiTransform#transformArea(float, float, float, float)}.
 */
public record GuiArea(float x, float y, float width, float height) {

    public float right() {
        return this.x + this.width;
    }

    public float bottom() {
        return this.y + this.height;
    }

}
