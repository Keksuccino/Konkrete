package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Function;

/**
 * The key or the localized name of something in the world, like the current biome.
 */
public final class LevelNamePlaceholder<T> extends WorldPlaceholder {

    private static final Parameter AS_KEY = SharedParameters.asKey(true);

    private final Function<LocalPlayer, ResourceKey<T>> key;
    private final Function<ResourceKey<T>, Component> name;

    /**
     * @param key Can return NULL if there is nothing with a key, which returns an empty text.
     */
    public LevelNamePlaceholder(@NotNull String id, @NotNull Function<LocalPlayer, ResourceKey<T>> key, @NotNull Function<ResourceKey<T>, Component> name) {
        super(id, Category.WORLD, "", AS_KEY);
        this.key = Objects.requireNonNull(key);
        this.name = Objects.requireNonNull(name);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        ResourceKey<T> value = this.key.apply(player);
        if (value == null) return null;
        return dps.getBoolean(AS_KEY) ? value.identifier().toString() : this.name.apply(value).getString();
    }

}
