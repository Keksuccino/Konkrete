package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;
import java.util.function.ToLongFunction;

/**
 * A single value of the player or the world that needs no settings.
 */
public final class WorldValuePlaceholder extends WorldPlaceholder {

    private final Function<LocalPlayer, String> value;

    private WorldValuePlaceholder(@NotNull String id, @NotNull Category category, @NotNull PlaceholderAvailability availability, @NotNull String fallback, @NotNull Function<LocalPlayer, String> value) {
        super(id, category, availability, fallback);
        this.value = value;
    }

    /**
     * Returns an empty text outside of worlds.
     *
     * @param value Can return NULL if there is no value, which returns an empty text too.
     */
    @NotNull
    public static WorldValuePlaceholder text(@NotNull String id, @NotNull Category category, @NotNull Function<LocalPlayer, String> value) {
        return text(id, category, PlaceholderAvailability.WORLD, value);
    }

    /**
     * For values that only exist in some worlds.
     *
     * @see #text(String, Category, Function)
     */
    @NotNull
    public static WorldValuePlaceholder text(@NotNull String id, @NotNull Category category, @NotNull PlaceholderAvailability availability, @NotNull Function<LocalPlayer, String> value) {
        return new WorldValuePlaceholder(id, category, availability, "", value);
    }

    /**
     * Returns {@code 0} outside of worlds.
     */
    @NotNull
    public static WorldValuePlaceholder wholeNumber(@NotNull String id, @NotNull Category category, @NotNull ToLongFunction<LocalPlayer> value) {
        return new WorldValuePlaceholder(id, category, PlaceholderAvailability.WORLD, "0", player -> String.valueOf(value.applyAsLong(player)));
    }

    /**
     * Always has a decimal point, also for whole numbers. Returns {@code 0.0} outside of worlds.
     */
    @NotNull
    public static WorldValuePlaceholder decimal(@NotNull String id, @NotNull Category category, @NotNull PlayerNumber value) {
        return new WorldValuePlaceholder(id, category, PlaceholderAvailability.WORLD, "0.0", player -> String.valueOf(value.get(player)));
    }

    /**
     * A whole number without percent sign. It's between 0 and 100, unless the value is larger than its maximum. Returns {@code 0} outside of worlds.
     */
    @NotNull
    public static WorldValuePlaceholder percentage(@NotNull String id, @NotNull Category category, @NotNull PlayerNumber value, @NotNull PlayerNumber max) {
        return new WorldValuePlaceholder(id, category, PlaceholderAvailability.WORLD, "0", player -> String.valueOf(toPercentage(value.get(player), max.get(player))));
    }

    static int toPercentage(float value, float max) {
        return ((value == 0.0F) || (max == 0.0F)) ? 0 : (int) ((value / max) * 100.0F);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        return this.value.apply(player);
    }

    @FunctionalInterface
    public interface PlayerNumber {

        float get(@NotNull LocalPlayer player);

    }

}
