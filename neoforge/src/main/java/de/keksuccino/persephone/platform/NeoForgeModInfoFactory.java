package de.keksuccino.persephone.platform;

import de.keksuccino.persephone.platform.mod.ModDependency;
import de.keksuccino.persephone.platform.mod.ModInfo;
import net.neoforged.neoforgespi.language.IConfigurable;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.locating.IModFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Turns the mods of NeoForge into {@link ModInfo}s. NeoForge has no methods for most of the values, so they get read from {@code neoforge.mods.toml},
 * with the same keys that NeoForge's own mod list screen uses.
 */
final class NeoForgeModInfoFactory {

    private NeoForgeModInfoFactory() {
    }

    @NotNull
    static ModInfo create(@NotNull IModInfo mod) {
        IConfigurable config = mod.getConfig();
        IConfigurable fileConfig = mod.getOwningFile().getConfig();
        // NeoForge replaces a missing description with a placeholder text
        String description = config.getConfigElement("description").isPresent() ? mod.getDescription() : "";
        Map<String, String> contact = new HashMap<>();
        putIfPresent(contact, "homepage", getText(config, "displayURL", "modUrl"));
        String issueTracker = getText(config, "issueTrackerURL");
        putIfPresent(contact, "issues", (issueTracker != null) ? issueTracker : getText(fileConfig, "issueTrackerURL"));
        String credits = getText(config, "credits");
        return new ModInfo(mod.getModId(), mod.getDisplayName(), mod.getVersion().toString(), description.strip(), getAuthors(config), (credits != null) ? credits : "", mod.getOwningFile().getLicense(), contact, getIconPath(config, fileConfig), null, mod.getDependencies().stream().map(NeoForgeModInfoFactory::createDependency).toList(), getParentId(mod));
    }

    /**
     * NeoForge only supports a single text for all authors, but some mods use a list.
     */
    @NotNull
    private static List<String> getAuthors(@NotNull IConfigurable config) {
        String authors = getText(config, "authors");
        return (authors != null) ? Arrays.stream(authors.split(",")).map(String::strip).filter(author -> !author.isEmpty()).toList() : List.of();
    }

    @Nullable
    private static String getIconPath(@NotNull IConfigurable config, @NotNull IConfigurable fileConfig) {
        String icon = getText(config, "iconFile");
        if (icon == null) icon = getText(fileConfig, "iconFile");
        // Mods without a square icon often have a banner
        if (icon == null) icon = getText(config, "logoFile");
        if (icon == null) icon = getText(fileConfig, "logoFile");
        // "<pack ID>#<path>" is a file in a resource pack, not in the mod
        if ((icon == null) || (icon.indexOf('#') > 0)) return null;
        // "<namespace>:<path>" is an asset
        int namespaceEnd = icon.indexOf(':');
        return (namespaceEnd > 0) ? "assets/" + icon.substring(0, namespaceEnd) + "/" + icon.substring(namespaceEnd + 1) : icon;
    }

    @Nullable
    private static String getParentId(@NotNull IModInfo mod) {
        IModFile parent = mod.getOwningFile().getFile().getDiscoveryAttributes().parent();
        return ((parent != null) && !parent.getModInfos().isEmpty()) ? parent.getModInfos().getFirst().getModId() : null;
    }

    @NotNull
    private static ModDependency createDependency(@NotNull IModInfo.ModVersion dependency) {
        ModDependency.Type type = switch (dependency.getType()) {
            case REQUIRED -> ModDependency.Type.REQUIRED;
            case OPTIONAL -> ModDependency.Type.OPTIONAL;
            case DISCOURAGED -> ModDependency.Type.DISCOURAGED;
            case INCOMPATIBLE -> ModDependency.Type.INCOMPATIBLE;
        };
        return new ModDependency(dependency.getModId(), type, IModInfo.UNBOUNDED.equals(dependency.getVersionRange()) ? "" : dependency.getVersionRange().toString());
    }

    private static void putIfPresent(@NotNull Map<String, String> map, @NotNull String key, @Nullable String value) {
        if (value != null) map.put(key, value);
    }

    /**
     * @return The value of the first key that exists and isn't blank. Lists get joined with commas, because mods can write every type of value, no matter what NeoForge expects.
     */
    @Nullable
    private static String getText(@NotNull IConfigurable config, @NotNull String... keys) {
        for (String key : keys) {
            Object value = config.getConfigElement(key).orElse(null);
            String text = (value instanceof List<?> list) ? list.stream().map(String::valueOf).collect(Collectors.joining(", ")) : ((value != null) ? value.toString() : "");
            if (!text.isBlank()) return text.strip();
        }
        return null;
    }

}
