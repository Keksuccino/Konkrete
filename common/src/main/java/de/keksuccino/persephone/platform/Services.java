package de.keksuccino.persephone.platform;

import de.keksuccino.persephone.platform.services.IPlatformCompatibilityLayer;
import de.keksuccino.persephone.platform.services.IPlatformHelper;

import java.util.ServiceLoader;

/**
 * Everything that works differently on every mod loader. Shared code only knows the interfaces, and every loader module comes with its own implementations of them.
 */
public class Services {

    public static final IPlatformHelper PLATFORM = load(IPlatformHelper.class);
    public static final IPlatformCompatibilityLayer COMPAT = load(IPlatformCompatibilityLayer.class);

    /**
     * Every loader module needs a file in {@code META-INF/services} with the full name of the interface as its name, and the full name of the implementation as its content.
     */
    public static <T> T load(Class<T> clazz) {
        return ServiceLoader.load(clazz).findFirst().orElseThrow(() -> new NullPointerException("Failed to load service for " + clazz.getName()));
    }

}