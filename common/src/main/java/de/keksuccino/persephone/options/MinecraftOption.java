package de.keksuccino.persephone.options;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.OptionInstance;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An option of Minecraft that can get read and changed without knowing its type, see {@link MinecraftOptions}. Only use it in the main thread.
 */
public abstract sealed class MinecraftOption permits InstanceOption, KeyMappingOption, FieldOption {

    private final String name;

    MinecraftOption(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return The name in {@code options.txt}, like {@code guiScale}, {@code key_key.jump} or {@code soundCategory_music}.
     */
    @NotNull
    public final String getName() {
        return this.name;
    }

    /**
     * @return The value exactly like in {@code options.txt}. Some options have their value in quotes there, like {@code "left"} for {@code mainHand}, see {@link #getText()}.
     *         Empty if Minecraft can't save the current value.
     */
    @NotNull
    public abstract String get();

    /**
     * @return Like {@link #get()}, but never in quotes, so it is better for showing it somewhere.
     */
    @NotNull
    public String getText() {
        return this.get();
    }

    /**
     * Changes the option, which also applies it if Minecraft can do that without a restart. Nothing gets saved, so call {@link MinecraftOptions#save()} afterwards.
     *
     * <p>Options that are more than a simple setting only get their new value. For example, {@code lang} and {@code resourcePacks} also need a reload of the resources.</p>
     *
     * @param value in the format of {@code options.txt}. The quotes that some options have there are not needed.
     * @return FALSE if the option doesn't support the value. It keeps its old one then.
     */
    public abstract boolean set(@NotNull String value);

    /**
     * @return NULL if this is a key or one of the few options that have no {@link OptionInstance}, like {@code lang} and {@code pauseOnLostFocus}.
     */
    @Nullable
    public OptionInstance<?> getOptionInstance() {
        return null;
    }

    /**
     * @return NULL if this isn't the option of a key.
     */
    @Nullable
    public KeyMapping getKeyMapping() {
        return null;
    }

}
