package de.keksuccino.persephone.platform;

import de.keksuccino.persephone.platform.services.IPlatformCompatibilityLayer;
import de.keksuccino.persephone.platform.services.IPlatformHelper;

import java.util.ServiceLoader;

/**
 * Everything that works differently on every mod loader. Mods can use {@link #PLATFORM} to ask for the mod loader, other mods and the directories of the game, in the same way on Fabric and NeoForge.
 *
 * <pre>{@code
 * if (Services.PLATFORM.isModLoaded("sodium")) LOGGER.info("Found Sodium {}", Services.PLATFORM.getModVersion("sodium"));
 * Path config = Services.PLATFORM.getConfigDirectory().resolve("mymod.txt");
 * }</pre>
 *
 * <p>Shared code only knows the interfaces, and every loader module of Persephone comes with its own implementations of them.</p>
 */
public class Services {

    /**
     * The mod loader, all loaded mods with their files, and the directories of the game. Works on clients and dedicated servers, already in the initializer of a mod. Only the methods for keybinds and
     * scissors need the client.
     */
    public static final IPlatformHelper PLATFORM = load(IPlatformHelper.class);
    /** What the client shows differently on every mod loader, which are the lines in the corner of the title screen. Only works on the client. */
    public static final IPlatformCompatibilityLayer COMPAT = load(IPlatformCompatibilityLayer.class);

    /**
     * Finds the implementation that the current loader module has for an interface. Only needed for new interfaces in Persephone itself, everything else is in {@link #PLATFORM} and {@link #COMPAT}.
     *
     * <p>Every loader module needs a file in {@code META-INF/services} with the full name of the interface as its name, and the full name of the implementation as its content.</p>
     *
     * @throws NullPointerException If the loader module has no implementation.
     */
    public static <T> T load(Class<T> clazz) {
        return ServiceLoader.load(clazz).findFirst().orElseThrow(() -> new NullPointerException("Failed to load service for " + clazz.getName()));
    }

}