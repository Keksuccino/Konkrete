package de.keksuccino.persephone.rendering;

import org.jetbrains.annotations.NotNull;

/**
 * Stops tooltips from showing up, for example while a screen gets drawn as the background of something else. Only use this in the main thread.
 */
public final class TooltipBlocker {

    private static int blockers;

    private TooltipBlocker() {
    }

    /**
     * Everything that asks for a tooltip in the action doesn't get one. Tooltips from before keep showing up.
     */
    public static void runWithoutTooltips(@NotNull Runnable action) {
        block();
        try {
            action.run();
        } finally {
            unblock();
        }
    }

    /**
     * Blocks tooltips until {@link #unblock()} got called as often as this. Always call that in a {@code finally} block, or nothing will ever show a tooltip again.
     */
    public static void block() {
        blockers++;
    }

    public static void unblock() {
        if (blockers > 0) blockers--;
    }

    /**
     * Custom tooltips that don't use the ones of Minecraft should check this too.
     */
    public static boolean isBlocked() {
        return blockers > 0;
    }

}
