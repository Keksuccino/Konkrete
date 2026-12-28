package de.keksuccino.persephone.platform;

import de.keksuccino.persephone.platform.mod.ModDependency;
import de.keksuccino.persephone.platform.mod.ModInfo;
import de.keksuccino.persephone.platform.mod.ModSide;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModEnvironment;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.Person;
import org.jetbrains.annotations.NotNull;
import java.util.stream.Collectors;

/**
 * Turns the mods of Fabric Loader into {@link ModInfo}s.
 */
final class FabricModInfoFactory {

    /** The size in pixels that the icon should at least have, if the mod has multiple ones. */
    private static final int PREFERRED_ICON_SIZE = 128;
    private static final String ANY_VERSION = "*";

    private FabricModInfoFactory() {
    }

    @NotNull
    static ModInfo create(@NotNull ModContainer mod) {
        ModMetadata metadata = mod.getMetadata();
        String credits = metadata.getContributors().stream().map(Person::getName).collect(Collectors.joining(", "));
        String parentId = mod.getContainingMod().map(parent -> parent.getMetadata().getId()).orElse(null);
        return new ModInfo(metadata.getId(), metadata.getName(), metadata.getVersion().getFriendlyString(), metadata.getDescription(), metadata.getAuthors().stream().map(Person::getName).toList(), credits, String.join(", ", metadata.getLicense()), metadata.getContact().asMap(), metadata.getIconPath(PREFERRED_ICON_SIZE).orElse(null), getSide(metadata.getEnvironment()), metadata.getDependencies().stream().map(FabricModInfoFactory::createDependency).toList(), parentId);
    }

    @NotNull
    private static ModSide getSide(@NotNull ModEnvironment environment) {
        return switch (environment) {
            case CLIENT -> ModSide.CLIENT;
            case SERVER -> ModSide.DEDICATED_SERVER;
            case UNIVERSAL -> ModSide.BOTH;
        };
    }

    @NotNull
    private static ModDependency createDependency(@NotNull net.fabricmc.loader.api.metadata.ModDependency dependency) {
        ModDependency.Type type = switch (dependency.getKind()) {
            case DEPENDS -> ModDependency.Type.REQUIRED;
            case RECOMMENDS -> ModDependency.Type.RECOMMENDED;
            case SUGGESTS -> ModDependency.Type.OPTIONAL;
            case CONFLICTS -> ModDependency.Type.DISCOURAGED;
            case BREAKS -> ModDependency.Type.INCOMPATIBLE;
        };
        // Multiple requirements are alternatives, only one of them has to match
        String versionRange = dependency.getVersionRequirements().stream().map(Object::toString).collect(Collectors.joining(" || "));
        return new ModDependency(dependency.getModId(), type, versionRange.equals(ANY_VERSION) ? "" : versionRange);
    }

}
