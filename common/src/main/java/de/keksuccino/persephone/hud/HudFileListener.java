package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.file.HudFile;
import de.keksuccino.persephone.hud.file.MethodReference;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Tells a mod without Persephone when something changes its parts. The method for that is in its HUD file, and only uses classes of Java:
 *
 * <pre>{@code
 * public static void onHudChange(String part, Map<String, Object> state) {
 *     if (part.equals("radar")) radarHidden = !(boolean)state.get("visible");
 * }
 * }</pre>
 */
final class HudFileListener implements Consumer<HudPart> {

    private static final Logger LOGGER = LogManager.getLogger();

    private final String modId;
    private final MethodReference reference;
    @Nullable
    private Method method;
    private boolean failed;

    private HudFileListener(@NotNull String modId, @NotNull MethodReference reference) {
        this.modId = modId;
        this.reference = reference;
    }

    static void register(@NotNull HudFile file) {
        PartRegistry.onChange(new HudFileListener(file.modId(), file.listener()));
    }

    @Override
    public void accept(@NotNull HudPart part) {
        if (this.failed || !part.getModId().equals(this.modId)) return;
        try {
            // Not earlier, because this loads the class
            if (this.method == null) {
                this.method = Class.forName(this.reference.className(), true, HudFileListener.class.getClassLoader()).getDeclaredMethod(this.reference.method(), String.class, Map.class);
                this.method.setAccessible(true);
            }
            this.method.invoke(null, part.getId().getPath(), createState(part));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            this.failed = true;
            LOGGER.error("[PERSEPHONE] The listener {} in the HUD file of '{}' failed, so it doesn't get called anymore!", this.reference, this.modId, ex);
        }
    }

    /**
     * It's a map, so new values never break the method of a mod.
     */
    @NotNull
    private static Map<String, Object> createState(@NotNull HudPart part) {
        Map<String, Object> state = new HashMap<>();
        state.put("visible", !part.isHidden());
        state.put("changed", part.state.isChanged());
        GuiArea area = part.getLastBounds();
        PartLayout layout = part.state.getLayout();
        if ((area == null) || (layout == null)) return state;
        state.put("x", area.x());
        state.put("y", area.y());
        state.put("width", area.width());
        state.put("height", area.height());
        state.put("scale_x", layout.totalScaleX);
        state.put("scale_y", layout.totalScaleY);
        state.put("opacity", layout.opacity);
        return state;
    }

}
