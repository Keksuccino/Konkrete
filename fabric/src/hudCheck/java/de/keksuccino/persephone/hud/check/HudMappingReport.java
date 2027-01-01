package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Turns problems of the part mapping into the message that a developer sees when a test fails.
 */
final class HudMappingReport {

    private HudMappingReport() {
    }

    /**
     * Describes everything that is wrong with the mapping. Empty if nothing is.
     *
     * @param current what the game draws now
     * @param changes the changes since the last saved snapshot. They know where the code of broken rules went.
     */
    @NotNull
    static String describe(@NotNull HudSnapshot current, @NotNull PartMapping mapping, @NotNull HudSnapshotDiff changes) {
        HudCoverage coverage = new HudCoverage(current, mapping);
        Map<PartMapping.Rule, String> broken = coverage.brokenRules();
        // Everything that a broken part draws is not mapped either, but that is the same problem. So only show what is left once these parts got fixed.
        HudCoverage fixed = broken.isEmpty() ? coverage : new HudCoverage(current, mapping.follow(changes));
        StringBuilder text = new StringBuilder();
        if (!broken.isEmpty()) text.append("\nBROKEN: the code of these parts is gone\n");
        broken.forEach((rule, problem) -> {
            String newName = changes.newName(rule.method());
            text.append("  ").append(rule.describeParts()).append(": ").append(newName.equals(rule.method()) ? problem : rule.method() + " is " + newName + " now").append('\n');
        });
        Map<String, List<HudCoverage.Uncovered>> byMethod = fixed.uncovered().stream().collect(Collectors.groupingBy(HudCoverage.Uncovered::method, LinkedHashMap::new, Collectors.toList()));
        if (!byMethod.isEmpty()) text.append("\nNOT MAPPED: the HUD draws this outside of every part").append(broken.isEmpty() ? "" : ", even after the broken ones are fixed").append('\n');
        byMethod.forEach((method, draws) -> {
            String callers = draws.getFirst().path().reversed().stream().skip(1).map(HudMethod::shortName).collect(Collectors.joining(" < "));
            text.append("  ").append(method).append(callers.isEmpty() ? "" : ", called by " + callers).append('\n');
            for (HudCoverage.Uncovered draw : draws) text.append("      ").append(draw.step().toLine().strip()).append('\n');
        });
        return text.toString();
    }

}
