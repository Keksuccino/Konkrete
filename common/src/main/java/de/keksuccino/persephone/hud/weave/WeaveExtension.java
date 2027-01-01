package de.keksuccino.persephone.hud.weave;

import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;
import java.util.HashMap;
import java.util.Map;

/**
 * Adds the markers to classes that mixins change, no matter which mod the mixins are from.
 *
 * <p><b>The moment is important.</b> {@link #export} is made for writing classes to the disk, but it's the only place where a class is really complete. MixinExtras applies things like {@code WrapOperation} and
 * {@code WrapMethod} as extension in {@code postApply}, which can run before or after this one. Mixin calls {@link #export} after all of that, and writes the same class node afterwards, so changes still
 * count.</p>
 */
final class WeaveExtension implements IExtension {

    private final HudWeaver weaver;
    private final GraphicsTypes graphics;
    private final ModSources mods;
    /** The classes that mixins get applied to right now. More than one is possible, because Mixin can load other classes while it's working on one. */
    private final Map<String, VanillaCalls> vanillaCalls = new HashMap<>();

    WeaveExtension(@NotNull HudWeaver weaver, @NotNull GraphicsTypes graphics, @NotNull ModSources mods) {
        this.weaver = weaver;
        this.graphics = graphics;
        this.mods = mods;
    }

    @Override
    public boolean checkActive(MixinEnvironment environment) {
        return true;
    }

    @Override
    public void preApply(ITargetClassContext context) {
        ClassNode type = context.getClassNode();
        if (!HudWeaver.getHudClasses().contains(type.name)) return;
        try {
            this.vanillaCalls.put(type.name, VanillaCalls.of(type, this.graphics));
        } catch (Exception | LinkageError ex) {
            HudWeaving.logFailure("vanilla class " + type.name, ex);
        }
    }

    @Override
    public void postApply(ITargetClassContext context) {
    }

    @Override
    public void export(MixinEnvironment environment, String name, boolean force, ClassNode type) {
        VanillaCalls calls = this.vanillaCalls.remove(type.name);
        try {
            if (this.weaver.weave(type, type.name.startsWith("net/minecraft/") ? ModSources.MINECRAFT : this.mods.getModOfClass(type.name), calls)) HudWeaving.markAsWoven(type.name);
        } catch (Exception | LinkageError ex) {
            // The weaver plans everything before it changes something, so the class should still be fine
            HudWeaving.logFailure("class " + type.name, ex);
        }
    }

}
