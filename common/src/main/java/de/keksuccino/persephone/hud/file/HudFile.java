package de.keksuccino.persephone.hud.file;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * The description of a mod's parts, which is normally in {@code assets/<mod ID>/persephone/hud.json}. Mods can have one without depending on Persephone.
 *
 * @param modId the mod that it describes
 * @param location where the file is, for messages
 * @param listener a static method of the mod that gets called when one of its parts gets changed, or NULL
 */
@ApiStatus.Internal
public record HudFile(@NotNull String modId, @NotNull String location, @NotNull List<HudFilePart> parts, @Nullable MethodReference listener) {
}
