package de.keksuccino.persephone.hud.trace;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Set;

/**
 * Describes a method that got markers, see {@link HudTrace}.
 *
 * <p>{@code className} and {@code method} are the names from the source code of the mod. Mixin and the Java compiler create names that are different after every start or build, like
 * {@code handler$zzk000$mymod$onRender} and {@code lambda$new$4}, so these never end up in here.</p>
 *
 * @param modId the mod that the code belongs to, or {@code minecraft}. For mixins, it's the mod of the mixin and not the one of the class that the mixin changes
 * @param className the class that has the method in the source code, so the mixin class for methods of mixins
 * @param method the name of the method. Lambdas have the method that creates them and a number, like {@code register#lambda1}
 * @param descriptor tells overloaded methods apart
 * @param callSites every call in the method that can draw something, where the first one is for {@link HudTrace#site} 1. Only vanilla methods have them, all others have an empty list
 * @param instance gives one method that draws many things a node for each of them, or NULL if the method only draws one thing
 */
@ApiStatus.Internal
public record TraceMarker(@NotNull Kind kind, @NotNull String modId, @NotNull String className, @NotNull String method, @NotNull String descriptor, @NotNull List<CallSite> callSites, @Nullable TraceInstances instance) {

    static final TraceMarker ROOT = new TraceMarker(Kind.ROOT, "", "", "", "", List.of(), null);

    /**
     * The class without its package, where nested classes look like {@code Outer$Inner}.
     */
    @NotNull
    public String simpleClassName() {
        return this.className.substring(this.className.lastIndexOf('.') + 1);
    }

    @Override
    @NotNull
    public String toString() {
        return (this.kind == Kind.ROOT) ? "ROOT" : this.modId + ":" + this.simpleClassName() + "#" + this.method;
    }

    public enum Kind {

        /** The start of every path. Nothing got marked there. */
        ROOT,
        /** A method of a vanilla class that draws the HUD. */
        VANILLA,
        /** A vanilla method that everybody uses to draw, like the ones of the graphics object. Says nothing about who draws. */
        HELPER,
        /** A method in a class of a mod. */
        MOD,
        /** A method of a mixin, which is now a part of the class that the mixin changes. */
        MIXIN,
        /** Not a method, but something that has its own ID, see {@link HudTrace#enterScope(TraceScope)}. */
        SCOPE

    }

    /**
     * A call that can draw something.
     *
     * @param method the name of the called method
     * @param sources the names of all fields and methods that the arguments of the call come from, for example {@code HOTBAR_SPRITE} or {@code getOffhandItem}. This way, it's possible to find a call
     *                without counting them
     */
    public record CallSite(@NotNull String method, @NotNull Set<String> sources) {
    }

}
