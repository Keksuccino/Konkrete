package de.keksuccino.persephone.item;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.ref.SoftReference;

/**
 * Items get their components, like their model and their name, from the data packs of a world, so they have none until a world got loaded for the first time.
 * This gets them from Minecraft's own data instead.
 */
final class VanillaItemData {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Soft, because the registries are big, and only parsing items without a world needs them again. */
    @Nullable
    private static SoftReference<HolderLookup.Provider> registries;
    private static boolean componentsBound = false;

    private VanillaItemData() {
    }

    /**
     * The registries of a world with only vanilla content. Creating them takes about a quarter of a second for the first time.
     */
    @NotNull
    static synchronized HolderLookup.Provider getRegistries() {
        HolderLookup.Provider current = (registries != null) ? registries.get() : null;
        if (current == null) {
            current = VanillaRegistries.createWorldLookup();
            registries = new SoftReference<>(current);
        }
        return current;
    }

    /**
     * Gives all items their components that have none yet. Never replaces the ones of a world, which always win, also if the world gets loaded after this.
     *
     * <p>Only the first call does something, even if it fails. So it must not run before all mods registered their items, because the ones that come later would stay without components until a world
     * got loaded.</p>
     */
    static synchronized void bindComponents() {
        if (componentsBound) return;
        // Also if it fails, because it would fail again, and trying it for every single item would make the game stutter
        componentsBound = true;
        try {
            for (DataComponentInitializers.PendingComponents<?> pending : BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(getRegistries())) {
                if (!pending.key().equals(Registries.ITEM)) continue;
                pending.forEach((item, components) -> {
                    if (!item.areComponentsBound()) item.bindComponents(components);
                });
            }
        } catch (Exception | LinkageError ex) {
            // Happens if an item of a mod needs something that only exists in a world with the data of the mod. Also always happens in development environments of NeoForge, because its check for
            // components doesn't accept the empty tags of the vanilla data. That check doesn't run in the normal game.
            LOGGER.warn("[PERSEPHONE] Failed to load the components of items without a world, so items can look different until a world got loaded!", ex);
        }
    }

}
