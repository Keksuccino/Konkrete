package de.keksuccino.persephone.window;

import com.mojang.blaze3d.platform.Window;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinWindow;
import net.minecraft.client.Minecraft;

/**
 * The scale of the GUI, which can be any number here, while {@link Window} only knows whole ones.
 *
 * <p>Vanilla resets the scale every time it calculates a new one, for example when the window gets resized or a screen opens, so code that wants its own scale has to set it again after that.
 * Everything that converts between GUI units and pixels of the window has to use {@link #get()}, because {@link Window#getGuiScale()} only returns the rounded down scale.</p>
 */
public final class GuiScale {

    private GuiScale() {
    }

    public static double get() {
        Window window = Minecraft.getInstance().getWindow();
        double precise = ((PreciseGuiScaleHolder)(Object)window).getPreciseGuiScale_Persephone();
        return (precise > 0.0D) ? precise : window.getGuiScale();
    }

    /**
     * True if the current scale got set with {@link #set(double)}. If not, everything works the same way as in vanilla.
     */
    public static boolean isCustom() {
        return ((PreciseGuiScaleHolder)(Object)Minecraft.getInstance().getWindow()).getPreciseGuiScale_Persephone() > 0.0D;
    }

    /**
     * Sets the scale and updates the scaled size of the window. This doesn't resize the open screen.
     *
     * @param scale can be a fraction and smaller than 1. Invalid scales count as 1.
     */
    public static void set(double scale) {
        Window window = Minecraft.getInstance().getWindow();
        double safeScale = (Double.isFinite(scale) && (scale > 0.0D)) ? scale : 1.0D;
        window.setGuiScale(Math.max(1, (int)Math.floor(safeScale)));
        // Has to come after setGuiScale, which removes the precise scale
        ((PreciseGuiScaleHolder)(Object)window).setPreciseGuiScale_Persephone(safeScale);
        AccessorMixinWindow accessor = (AccessorMixinWindow)(Object)window;
        accessor.set_guiScaledWidth_Persephone((int)Math.ceil(window.getWidth() / safeScale));
        accessor.set_guiScaledHeight_Persephone((int)Math.ceil(window.getHeight() / safeScale));
    }

    /**
     * Goes back to the scale from the video settings.
     */
    public static void reset() {
        Minecraft minecraft = Minecraft.getInstance();
        Window window = minecraft.getWindow();
        window.setGuiScale(window.calculateScale(minecraft.options.guiScale().get(), minecraft.options.forceUnicodeFont().get()));
    }

}
