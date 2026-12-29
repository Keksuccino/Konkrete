package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A placeholder that needs a world. Outside of worlds, and if something goes wrong, it returns a fixed text.
 */
public abstract class WorldPlaceholder extends BuiltInPlaceholder {

    protected final String fallback;

    /**
     * @param fallback The text while there is no value.
     */
    protected WorldPlaceholder(@NotNull String id, @NotNull Category category, @NotNull String fallback, @NotNull Parameter... parameters) {
        this(id, category, PlaceholderAvailability.WORLD, fallback, parameters);
    }

    /**
     * For placeholders that only work in some worlds.
     */
    protected WorldPlaceholder(@NotNull String id, @NotNull Category category, @NotNull PlaceholderAvailability availability, @NotNull String fallback, @NotNull Parameter... parameters) {
        super(id, category, availability, parameters);
        this.fallback = fallback;
    }

    /**
     * @return NULL if there is no value right now, which returns the fallback.
     */
    @Nullable
    protected abstract String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level);

    @Override
    @NotNull
    public final String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        LocalPlayer player = Minecraft.getInstance().player;
        ClientLevel level = Minecraft.getInstance().level;
        if ((player == null) || (level == null)) return this.fallback;
        try {
            String text = this.read(dps, player, level);
            return (text != null) ? text : this.fallback;
        } catch (RuntimeException ex) {
            // Entities and items of other mods can fail. The parser would show the raw placeholder then, but numbers have to stay numbers for calculations and progress bars.
            this.logProblem(dps, "Failed to get the value of this placeholder", ex);
            return this.fallback;
        }
    }

    @Override
    public boolean canRunAsync() {
        return false;
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
