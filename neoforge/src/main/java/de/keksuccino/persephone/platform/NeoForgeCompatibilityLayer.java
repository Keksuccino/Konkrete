package de.keksuccino.persephone.platform;

import de.keksuccino.persephone.platform.services.IPlatformCompatibilityLayer;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.internal.BrandingControl;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

public class NeoForgeCompatibilityLayer implements IPlatformCompatibilityLayer {

    @Override
    public @NotNull List<Component> getTitleScreenBrandingLines() {
        List<Component> lines = new ArrayList<>();
        // With Minecraft's own line, and not reversed. The title screen reverses the lines, because it draws them from bottom to top.
        BrandingControl.forEachLine(true, false, (index, line) -> lines.add(Component.literal(line)));
        return lines;
    }

}
