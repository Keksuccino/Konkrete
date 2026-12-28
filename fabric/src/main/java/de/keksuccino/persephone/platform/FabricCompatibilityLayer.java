package de.keksuccino.persephone.platform;

import de.keksuccino.persephone.platform.services.IPlatformCompatibilityLayer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.util.List;

public class FabricCompatibilityLayer implements IPlatformCompatibilityLayer {

    /**
     * Builds the same text as {@link net.minecraft.client.gui.screens.TitleScreen}, which has no method for it.
     */
    @Override
    public @NotNull List<Component> getTitleScreenBrandingLines() {
        String version = "Minecraft " + SharedConstants.getCurrentVersion().name();
        if (Minecraft.getInstance().isDemo()) version += " Demo";
        if (Minecraft.checkModStatus().shouldReportAsModified()) version += I18n.get("menu.modded");
        return List.of(Component.literal(version));
    }

}
