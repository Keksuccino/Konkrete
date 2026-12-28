package de.keksuccino.persephone.media.video.player;

import org.jetbrains.annotations.ApiStatus;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTDisconnect;

/**
 * Knows if the OpenAL context of Minecraft can get used right now. Minecraft destroys it and creates a new one when it loads its sound engine again, for example because the audio device or the
 * resource packs changed, and also destroys it when the game closes or crashes. Everything that got created in the old context is gone then, but its numbers can belong to sounds of Minecraft in the
 * new one, so they must never get used again. That's why everything gets freed before the context goes away.<br>
 * No function of OpenAL may get called without asking {@link #isUsable()} first, because LWJGL never works again if it gets used before Minecraft initialized it.
 */
public final class OpenAlContext {

    /** Has to get written after the other fields and read before them, because the audio thread reads them without a lock. */
    private static volatile boolean created;
    private static long device;
    private static boolean supportsDisconnections;

    private OpenAlContext() {
    }

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public static void afterCreate(long device, boolean supportsDisconnections) {
        OpenAlContext.device = device;
        OpenAlContext.supportsDisconnections = supportsDisconnections;
        created = true;
    }

    /**
     * Gets called by the game, never call this yourself. Waits until the audio thread doesn't use OpenAL anymore. The videos go on without sound until there is a new context.
     */
    @ApiStatus.Internal
    public static void beforeDestroy() {
        created = false;
        AudioThread.INSTANCE.releaseOutputs();
    }

    /**
     * If there is a context and its audio device still works. When a device gets unplugged, OpenAL just stops everything that plays on it, until Minecraft notices it and goes on with another device.<br>
     * Only for the audio thread. While it works with an audio output, the context can't go away.
     */
    static boolean isUsable() {
        return created && (!supportsDisconnections || (ALC10.alcGetInteger(device, EXTDisconnect.ALC_CONNECTED) != 0));
    }

}
