package de.keksuccino.persephone.window.cursor;

import com.mojang.blaze3d.platform.cursor.CursorType;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Gets added to {@link CursorType} by a mixin, because vanilla forgets which cursor of the system it created. Use {@link StandardCursor#of(CursorType)} instead of this.
 */
@ApiStatus.Internal
public interface StandardCursorHolder {

    /**
     * NULL if it's no cursor of the system.
     */
    @Nullable
    StandardCursor getStandardCursor_Persephone();

    void setStandardCursor_Persephone(@Nullable StandardCursor cursor);

}
