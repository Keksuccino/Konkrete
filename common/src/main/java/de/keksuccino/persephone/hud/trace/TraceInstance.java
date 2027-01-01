package de.keksuccino.persephone.hud.trace;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;

/**
 * Tells apart the things that one method draws, for example the modules of a HUD mod.
 *
 * @param type the class of the object, which is often enough, because many mods have one class for every module
 * @param name the ID or name that the mod gave the object, or NULL if there is none
 * @param number 0 for the first object, 1 for the second one with the same type and name, and so on. <b>Can be different after a restart</b>, because it depends on which one gets drawn first
 */
@ApiStatus.Internal
public record TraceInstance(@NotNull String type, @Nullable String name, int number) {

    boolean matches(@NotNull String type, @Nullable String name) {
        return this.type.equals(type) && Objects.equals(this.name, name);
    }

    @NotNull
    public String simpleType() {
        return this.type.substring(this.type.lastIndexOf('.') + 1);
    }

    @Override
    @NotNull
    public String toString() {
        return this.simpleType() + ((this.name != null) ? "=" + this.name : "") + ((this.number != 0) ? "#" + this.number : "");
    }

}
