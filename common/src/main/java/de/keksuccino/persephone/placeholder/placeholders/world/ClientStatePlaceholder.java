package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * A value without settings that the client also knows outside of worlds, like what the HUD shows. The value has to have its own text for that case.
 */
public final class ClientStatePlaceholder extends BuiltInPlaceholder {

    private final Supplier<String> value;
    private final boolean threadSafe;

    /**
     * @param threadSafe If the value can get read in every thread, and not only in the main thread.
     */
    public ClientStatePlaceholder(@NotNull String id, @NotNull PlaceholderCategory category, boolean threadSafe, @NotNull Supplier<String> value) {
        super(id, category);
        this.value = Objects.requireNonNull(value);
        this.threadSafe = threadSafe;
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        return this.value.get();
    }

    @Override
    public boolean canRunAsync() {
        return this.threadSafe;
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
