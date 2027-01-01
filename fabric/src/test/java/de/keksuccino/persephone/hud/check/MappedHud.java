package de.keksuccino.persephone.hud.check;

import de.keksuccino.persephone.hud.weave.VanillaHudMap;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Gives the tests the same map of the HUD that the mod uses.
 */
final class MappedHud {

    private MappedHud() {
    }

    @NotNull
    static PartMapping readMapping() {
        return new PartMapping(new TreeMap<>(VanillaHudMap.getRules()).entrySet().stream().map(MappedHud::createRule).toList());
    }

    @NotNull
    private static PartMapping.Rule createRule(@NotNull Map.Entry<String, List<VanillaHudMap.Rule>> entry) {
        String[] method = entry.getKey().split("#");
        return PartMapping.Rule.of(method[0].replace('.', '/'), method[1], entry.getValue().stream().map(VanillaHudMap.Rule::partId).distinct().toList());
    }

}
