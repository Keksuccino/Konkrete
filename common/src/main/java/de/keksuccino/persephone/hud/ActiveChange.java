package de.keksuccino.persephone.hud;

import org.jetbrains.annotations.NotNull;

/**
 * What a {@link HudChange} does in the current frame, where animations can be somewhere between two states.
 *
 * @param from what the animation started with, or the same as {@code to} if there is none
 * @param to what the mod set
 * @param progress how far the animation from one to the other is, from 0 to 1. Some easings go a bit further in both directions.
 * @param weight how much the change does at all, from 0 to 1. Goes up and down when the rule of the change switches with an animation.
 */
record ActiveChange(@NotNull HudChange.Values from, @NotNull HudChange.Values to, float progress, float weight) {

    /**
     * Mixes a number of both states, and then with the one that changes nothing.
     */
    float mix(float from, float to, float neutral) {
        return lerp(this.weight, neutral, lerp(this.progress, from, to));
    }

    static float lerp(float progress, float from, float to) {
        // Without the check, the result would not be exactly the same number at the end, and the part would count as changed
        return (progress == 1.0F) ? to : from + ((to - from) * progress);
    }

}
