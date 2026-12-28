package de.keksuccino.persephone.window.cursor;

import com.mojang.blaze3d.platform.cursor.CursorType;
import org.jetbrains.annotations.NotNull;

/**
 * A mouse cursor that can get selected with {@link MouseCursors}. There are {@link StandardCursor}s of the system and own {@link ImageCursor}s.
 */
public interface MouseCursor {

    /**
     * The cursor for everything in vanilla that works with cursors, like {@code GuiGraphicsExtractor#requestCursor}. Has to get called in the main thread.
     */
    @NotNull
    CursorType getType();

}
