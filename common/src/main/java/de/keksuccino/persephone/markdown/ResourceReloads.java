package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.lifecycle.ClientHooks;

/**
 * Counts how often Minecraft loaded its resources, because that can replace every font.
 */
final class ResourceReloads {

    private static volatile int count = 0;

    static {
        ClientHooks.RELOAD_FINISH.register(() -> count++);
    }

    private ResourceReloads() {
    }

    static int getCount() {
        return count;
    }

}
