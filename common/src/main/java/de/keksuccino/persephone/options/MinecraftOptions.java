package de.keksuccino.persephone.options;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Finds all options of Minecraft by the names they have in {@code options.txt}, also the keys and the ones that mods add there. Good if the user chooses the option.
 * If you already know which one you need, Minecraft's own methods like {@code Minecraft.getInstance().options.fov()} are better.
 *
 * <pre>{@code
 * MinecraftOption option = MinecraftOptions.get("guiScale");
 * if ((option != null) && option.set("3")) MinecraftOptions.save();
 * }</pre>
 *
 * <p>Only use this on the client and in the main thread, and not before Minecraft loaded its options.</p>
 */
public final class MinecraftOptions {

    private static final String KEY_PREFIX = "key_";

    @Nullable
    private static Index index;

    private MinecraftOptions() {
    }

    /**
     * Finds an option by its name.
     *
     * @param name The name that the option has in {@code options.txt}, like {@code guiScale} or {@code soundCategory_music}. The ones of keybinds are {@code key_} and the name of the keybind, like
     *             {@code key_key.jump}. Upper and lower case matter.
     * @return NULL if there is no such option.
     */
    @Nullable
    public static MinecraftOption get(@NotNull String name) {
        return getIndex().optionsByName().get(name);
    }

    /**
     * @return Unmodifiable and in the order of {@code options.txt}.
     */
    @NotNull
    public static Collection<MinecraftOption> getAll() {
        return getIndex().optionsByName().values();
    }

    /**
     * Writes all options to {@code options.txt} and tells the server about the ones it needs to know.
     */
    public static void save() {
        Minecraft.getInstance().options.save();
    }

    /**
     * Mod loaders replace the array with the keys when they add the ones of mods, so everything from before that is outdated.
     */
    @NotNull
    private static Index getIndex() {
        Options options = Minecraft.getInstance().options;
        if ((index == null) || (index.options() != options) || (index.keyMappings() != options.keyMappings)) index = new Index(options, options.keyMappings, findOptions(options));
        return index;
    }

    @NotNull
    static Map<String, MinecraftOption> findOptions(@NotNull Options options) {
        Map<String, KeyMapping> keyMappings = new HashMap<>();
        for (KeyMapping keyMapping : options.keyMappings) {
            keyMappings.put(KEY_PREFIX + keyMapping.getName(), keyMapping);
        }
        Map<String, MinecraftOption> optionsByName = new LinkedHashMap<>();
        OptionTraversal.visitAll(options, new OptionTraversal.Visitor() {
            @Override
            public void visitInstance(@NotNull String name, @NotNull OptionInstance<?> instance) {
                optionsByName.put(name, new InstanceOption<>(name, instance));
            }
            @Override
            public <T> T visitField(@NotNull String name, T value, @NotNull Function<String, T> reader, @NotNull Function<T, String> writer) {
                KeyMapping keyMapping = keyMappings.get(name);
                optionsByName.put(name, (keyMapping != null) ? new KeyMappingOption(name, keyMapping) : new FieldOption(name, options));
                return value;
            }
        });
        return Collections.unmodifiableMap(optionsByName);
    }

    private record Index(@NotNull Options options, @NotNull KeyMapping[] keyMappings, @NotNull Map<String, MinecraftOption> optionsByName) {
    }

}
