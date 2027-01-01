package de.keksuccino.persephone.hud.weave;

import org.jetbrains.annotations.NotNull;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Knows which mods need which other ones. A library that draws something for a mod gets recognized this way.
 */
final class ModDependencies {

    private final Map<String, Set<String>> dependencies = new HashMap<>();

    void add(@NotNull String modId, @NotNull String dependency) {
        this.dependencies.computeIfAbsent(modId, key -> new HashSet<>()).add(dependency);
    }

    /**
     * @return True if the first mod needs the second one, also if it's only because something else that it needs does.
     */
    boolean needs(@NotNull String modId, @NotNull String dependency) {
        return !modId.equals(dependency) && this.needs(modId, dependency, new HashSet<>());
    }

    private boolean needs(@NotNull String modId, @NotNull String dependency, @NotNull Set<String> visited) {
        if (!visited.add(modId)) return false;
        Set<String> needed = this.dependencies.getOrDefault(modId, Set.of());
        return needed.contains(dependency) || needed.stream().anyMatch(other -> this.needs(other, dependency, visited));
    }

}
