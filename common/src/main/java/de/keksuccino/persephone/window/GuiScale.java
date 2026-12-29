package de.keksuccino.persephone.window;

import com.mojang.blaze3d.platform.Window;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinWindow;
import net.minecraft.client.Minecraft;

/**
 * The scale of the GUI, which can be any number here, while {@link Window} only knows whole ones.
 *
 * <p>Vanilla goes back to its own scale when the size of the window changes, and when the player changes the GUI scale or the font options. Code that wants its own scale has to set it again after
 * that.</p>
 *
 * <p><b>The scale stays when another screen opens.</b> So a screen with its own scale has to go back to the normal one when it closes, otherwise all following screens have it too:</p>
 *
 * <pre>{@code
 * // Also runs again after vanilla changed the scale
 * protected void init() {
 *     GuiScale.set(1.5D);
 *     this.width = this.minecraft.getWindow().getGuiScaledWidth();
 *     this.height = this.minecraft.getWindow().getGuiScaledHeight();
 *     // Add the widgets here
 * }
 *
 * public void removed() {
 *     GuiScale.reset();
 * }
 * }</pre>
 *
 * <p>Everything that converts between GUI units and pixels of the window has to use {@link #get()}, because {@link Window#getGuiScale()} only returns the rounded down scale. Only use this class in
 * the main thread of the client, and not before the window exists.</p>
 */
public final class GuiScale {

    private GuiScale() {
    }

    /**
     * Returns how many pixels of the window a GUI unit has, no matter if the scale comes from vanilla or from {@link #set(double)}.
     */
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
     * Sets the scale and updates the scaled size of the window. It stays until {@link #reset()} gets called or vanilla calculates its own scale again, like after resizing the window.
     *
     * <p>The open screen doesn't notice the change, so its widgets stay where they are. Tell it the new size, but never with {@code Minecraft.resizeGui()}, because that goes back to the scale of
     * vanilla:</p>
     *
     * <pre>{@code
     * GuiScale.set(1.5D);
     * Minecraft minecraft = Minecraft.getInstance();
     * Screen screen = minecraft.gui.screen();
     * if (screen != null) screen.resize(minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight());
     * }</pre>
     *
     * <p>Don't do that inside of {@code init()} of the screen, because resizing calls it again, which would never end. See the example of {@link GuiScale} for that.</p>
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
     * Goes back to the scale from the video settings. The open screen doesn't notice the change, so call {@code Minecraft.getInstance().resizeGui()} instead if it should stay open. That does the same
     * and also resizes the screen.
     */
    public static void reset() {
        Minecraft minecraft = Minecraft.getInstance();
        Window window = minecraft.getWindow();
        window.setGuiScale(window.calculateScale(minecraft.options.guiScale().get(), minecraft.options.forceUnicodeFont().get()));
    }

}
