package de.keksuccino.persephone.rendering.widget;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RendererWidgetTest {

    private final RendererWidget widget = new RendererWidget(1, 2, 3, 4, (graphics, mouseX, mouseY, partial, x, y, width, height, renderer) -> {
    });

    @Test
    void identifierCanGetSetAndRemoved() {
        assertNull(this.widget.getWidgetIdentifier_Persephone());
        assertSame(this.widget, this.widget.setWidgetIdentifier_Persephone("test"));
        assertEquals("test", this.widget.getWidgetIdentifier_Persephone());
        this.widget.setWidgetIdentifier_Persephone(null);
        assertNull(this.widget.getWidgetIdentifier_Persephone());
    }

    @Test
    void focusIsNeverPossible() {
        assertFalse(this.widget.isFocusable());
        assertFalse(this.widget.isNavigable());
        assertThrows(RuntimeException.class, () -> this.widget.setFocusable(true));
        assertThrows(RuntimeException.class, () -> this.widget.setNavigable(true));
    }

}
