package de.keksuccino.persephone.window;

import com.mojang.blaze3d.platform.Window;
import org.jetbrains.annotations.ApiStatus;

/**
 * Gets added to {@link Window} by a mixin. Use {@link GuiScale} instead of this.
 */
@ApiStatus.Internal
public interface PreciseGuiScaleHolder {

    /**
     * 0 if there is no precise scale, which means that the whole scale of vanilla applies.
     */
    double getPreciseGuiScale_Persephone();

    void setPreciseGuiScale_Persephone(double scale);

}
