package de.keksuccino.persephone.hud.weave;

import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;

/**
 * Passes all classes of mods to {@link HudWeaving#transform(String, byte[])} while they get loaded.
 *
 * <p>Fabric Loader has no official way for mods to change classes without Mixin. But its class loader sends every class through a Mixin transformer that is in a private field, so this replaces the transformer
 * with one that also does the rest. Other mods, like Essential, do the same. If a future version of the loader works differently, this does nothing except for logging it, and then only the classes that
 * mixins change get markers.</p>
 */
final class FabricClassHook {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String TRANSFORM_METHOD = "transformClassBytes";

    private FabricClassHook() {
    }

    static void install() {
        try {
            Object launcher = FabricLauncherBase.getLauncher();
            Object classLoader = getField(launcher, "classLoader").get(launcher);
            Field transformerField = getField(classLoader, "mixinTransformer");
            IMixinTransformer original = (IMixinTransformer)transformerField.get(classLoader);
            transformerField.set(classLoader, wrap(original));
        } catch (Exception | LinkageError ex) {
            LOGGER.warn("[PERSEPHONE] This version of Fabric Loader works differently, so parts of other mods in the HUD can't get recognized exactly.", ex);
        }
    }

    /**
     * A proxy, so this also works if a new version of Mixin adds methods to the interface.
     */
    @NotNull
    private static IMixinTransformer wrap(@NotNull IMixinTransformer original) {
        return (IMixinTransformer)Proxy.newProxyInstance(IMixinTransformer.class.getClassLoader(), new Class<?>[]{IMixinTransformer.class}, (proxy, method, arguments) -> {
            Object result;
            try {
                result = method.invoke(original, arguments);
            } catch (InvocationTargetException ex) {
                throw ex.getCause();
            }
            boolean transformed = (result instanceof byte[]) && method.getName().equals(TRANSFORM_METHOD);
            return transformed ? HudWeaving.transform((String)arguments[0], (byte[])result) : result;
        });
    }

    @NotNull
    private static Field getField(@NotNull Object object, @NotNull String name) throws NoSuchFieldException {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

}
