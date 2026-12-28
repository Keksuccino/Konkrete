package de.keksuccino.persephone.platform.mod;

import org.jetbrains.annotations.NotNull;

/**
 * What a mod says about another mod, which doesn't have to be loaded.
 *
 * @param versionRange the versions this is about, in the syntax of the mod loader, like {@code >=1.2.0} on Fabric and {@code [1.2.0,)} on NeoForge. Empty if it is about all versions.
 */
public record ModDependency(@NotNull String modId, @NotNull Type type, @NotNull String versionRange) {

    public enum Type {

        REQUIRED,
        /** Only exists on Fabric. */
        RECOMMENDED,
        OPTIONAL,
        /** Both mods work together, but with problems. */
        DISCOURAGED,
        /** The game doesn't start with both mods. */
        INCOMPATIBLE

    }

}
