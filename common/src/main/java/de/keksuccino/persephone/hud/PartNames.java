package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.find.PartFinder;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.platform.mod.ModInfo;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Finds names for parts that players can read.
 */
final class PartNames {

    private static final String KEY_PREFIX = "hud_part.";
    /** Words that people write in capital letters. */
    private static final Set<String> ACRONYMS = Set.of("fps", "cps", "tps", "hud", "xp", "id", "ui", "cpu", "gpu", "ram", "pvp", "lmb", "rmb", "tnt", "npc", "ip", "ms", "xyz", "f3", "hp", "bps");
    /** These say nothing without what is in front of them. */
    private static final Set<String> SIDES = Set.of("left", "right", "top", "bottom", "center");

    private PartNames() {
    }

    @NotNull
    static String getDisplayName(@NotNull HudPart part) {
        Object givenName = part.state.givenName;
        if (givenName instanceof Component component) return component.getString();
        if (givenName != null) return Language.getInstance().getOrDefault(givenName.toString(), givenName.toString());
        String key = getTranslationKey(part);
        return Language.getInstance().getOrDefault(key, makeReadable(part.getId().getPath(), () -> getModName(part.getModId())));
    }

    /**
     * Returns something like {@code hud_part.minecraft.hotbar.offhand}.
     */
    @NotNull
    static String getTranslationKey(@NotNull HudPart part) {
        return KEY_PREFIX + part.getModId() + "." + part.getId().getPath().replace('/', '.');
    }

    @NotNull
    private static String getModName(@NotNull String modId) {
        ModInfo mod = Services.PLATFORM.getLoadedMod(modId);
        return (mod != null) ? mod.name() : modId;
    }

    /**
     * Turns {@code overlay/fps_display} into {@code FPS Display}.
     *
     * @param modName returns the name of the mod, which is the best name for a part that is only called {@code hud}
     */
    @NotNull
    static String makeReadable(@NotNull String path, @NotNull Supplier<String> modName) {
        int start = path.lastIndexOf('/') + 1;
        if ((start > 0) && SIDES.contains(path.substring(start))) start = path.lastIndexOf('/', start - 2) + 1;
        String lastPart = path.substring(start);
        String[] words = lastPart.split("[/_.-]+");
        // If there is more than one, they have a number
        if (lastPart.matches(PartFinder.NAMELESS + "(_\\d+)?")) words[0] = modName.get();
        StringBuilder name = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (!name.isEmpty()) name.append(' ');
            name.append(ACRONYMS.contains(word) ? word.toUpperCase(Locale.ROOT) : word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1));
        }
        return name.isEmpty() ? path : name.toString();
    }

}
