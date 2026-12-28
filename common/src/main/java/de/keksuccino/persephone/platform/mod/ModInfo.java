package de.keksuccino.persephone.platform.mod;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Map;

/**
 * What a loaded mod says about itself. Looks the same on all mod loaders, texts that a mod doesn't have are empty.
 *
 * <pre>{@code
 * ModInfo mod = Services.PLATFORM.getLoadedMod("mymod");
 * if (mod != null) LOGGER.info("{} {} by {}", mod.name(), mod.version(), String.join(", ", mod.authors()));
 * }</pre>
 *
 * @param credits      names of contributors, or a free text
 * @param license      the names of all licenses, separated by commas
 * @param contact      links and addresses by their type. Mods often have {@code homepage}, {@code issues}, {@code sources}, {@code email} or {@code irc}, but can use other types too.
 * @param iconPath     the path inside of the mod file, for {@link de.keksuccino.persephone.platform.services.IPlatformHelper#openModFile}. NULL if there is no icon.
 * @param side         where the mod runs. NULL on NeoForge, because mods don't declare it there.
 * @param parentId     the mod that brings this one along inside of its own file, or NULL if it got installed on its own
 */
public record ModInfo(@NotNull String id, @NotNull String name, @NotNull String version, @NotNull String description, @NotNull List<String> authors, @NotNull String credits, @NotNull String license, @NotNull Map<String, String> contact, @Nullable String iconPath, @Nullable ModSide side, @NotNull List<ModDependency> dependencies, @Nullable String parentId) {

    public ModInfo {
        authors = List.copyOf(authors);
        contact = Map.copyOf(contact);
        dependencies = List.copyOf(dependencies);
    }

    @Nullable
    public String homepage() {
        return this.contact.get("homepage");
    }

    @Nullable
    public String issueTracker() {
        return this.contact.get("issues");
    }

    /**
     * @return Where the source code of the mod is. Always NULL on NeoForge, because mods don't declare it there.
     */
    @Nullable
    public String sourceCode() {
        return this.contact.get("sources");
    }

    /**
     * @return What the mod says about the other mod, or NULL if it doesn't mention it.
     */
    @Nullable
    public ModDependency getDependency(@NotNull String modId) {
        for (ModDependency dependency : this.dependencies) {
            if (dependency.modId().equals(modId)) return dependency;
        }
        return null;
    }

}
