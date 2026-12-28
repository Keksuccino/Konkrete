package de.keksuccino.persephone.options;

import de.keksuccino.persephone.platform.Services;
import net.minecraft.client.KeyMapping;
import org.jetbrains.annotations.NotNull;

final class KeyMappingOption extends MinecraftOption {

    private final KeyMapping keyMapping;

    KeyMappingOption(@NotNull String name, @NotNull KeyMapping keyMapping) {
        super(name);
        this.keyMapping = keyMapping;
    }

    @Override
    public @NotNull String get() {
        return this.keyMapping.saveString();
    }

    @Override
    public boolean set(@NotNull String value) {
        try {
            Services.PLATFORM.setKeyMappingFromString(this.keyMapping, value);
        } catch (IllegalArgumentException ex) {
            return false;
        }
        // Without this, the old key would still work, and the new one wouldn't
        KeyMapping.resetMapping();
        return true;
    }

    @Override
    public @NotNull KeyMapping getKeyMapping() {
        return this.keyMapping;
    }

}
