package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Turns the changes of the HUD into the message that a developer sees when a test fails. */
final class SnapshotChangeReport {

    /** More lines than this don't help anybody. The snapshot file has all of them. */
    private static final int MAX_DETAILS = 9;

    private static final Map<SnapshotChange.Kind, String> TITLES = new EnumMap<>(Map.of(
            SnapshotChange.Kind.ADDED, "NEW: decide which part it belongs to, or if it is a part of its own",
            SnapshotChange.Kind.REMOVED, "GONE: remove it from the mapping if it was in there",
            SnapshotChange.Kind.MOVED, "RENAMED OR MOVED: point VanillaHudMap and the mixins to the new place",
            SnapshotChange.Kind.REORDERED, "OTHER ORDER OR OTHER CALLS: check that parts are still above and below the right things",
            SnapshotChange.Kind.PARAMETERS, "OTHER PARAMETERS: update mixins that target these methods",
            SnapshotChange.Kind.DETAILS, "ONLY POSITIONS, SIZES, COLORS, TEXTS OR NAMES OF DRAW METHODS: nothing to do for the mapping"
    ));

    /** Changes of a place or its parameters matter for the rules, even if everything in the method belongs to one part. */
    private static final Set<SnapshotChange.Kind> AFFECTS_RULES = EnumSet.of(SnapshotChange.Kind.MOVED, SnapshotChange.Kind.PARAMETERS);

    private final HudCoverage before;
    private final HudCoverage after;
    private final StringBuilder text = new StringBuilder();

    private SnapshotChangeReport(@NotNull HudCoverage before, @NotNull HudCoverage after) {
        this.before = before;
        this.after = after;
    }

    /**
     * Describes all changes, the ones that can affect the mapping first.
     *
     * @param before The mapped parts in the old snapshot, so things that are gone still have a part.
     * @param after The mapped parts in the new snapshot.
     */
    @NotNull
    static String describe(@NotNull List<SnapshotChange> changes, @NotNull HudCoverage before, @NotNull HudCoverage after) {
        SnapshotChangeReport report = new SnapshotChangeReport(before, after);
        List<SnapshotChange> inside = changes.stream().filter(report::isInsideParts).toList();
        List<SnapshotChange> outside = changes.stream().filter(change -> !inside.contains(change)).toList();
        report.describeOutside(outside);
        report.describeInside(inside);
        return report.text.toString();
    }

    private boolean isInsideParts(@NotNull SnapshotChange change) {
        if (change.before().isEmpty() && change.after().isEmpty()) return false;
        if (AFFECTS_RULES.contains(change.kind()) && (change.before().stream().anyMatch(this.before::hasRule) || change.after().stream().anyMatch(this.after::hasRule))) return false;
        return change.before().stream().allMatch(this.before::isInsideParts) && change.after().stream().allMatch(this.after::isInsideParts);
    }

    private Set<String> partsOf(@NotNull SnapshotChange change) {
        Set<String> parts = new TreeSet<>();
        change.before().forEach(method -> parts.addAll(this.before.partsOf(method)));
        change.after().forEach(method -> parts.addAll(this.after.partsOf(method)));
        return parts;
    }

    private void describeOutside(@NotNull List<SnapshotChange> changes) {
        SnapshotChange.Kind kind = null;
        for (SnapshotChange change : changes) {
            if (change.kind() != kind) this.text.append('\n').append(TITLES.get(kind = change.kind())).append('\n');
            Set<String> parts = this.partsOf(change);
            this.text.append("  ").append(change.text()).append(parts.isEmpty() || parts.size() > 4 ? "" : "  [" + String.join(", ", parts) + "]").append('\n');
            List<String> details = change.details();
            int limit = kind == SnapshotChange.Kind.DETAILS ? Math.min(details.size(), MAX_DETAILS) : details.size();
            for (String detail : details.subList(0, limit)) this.text.append("      ").append(detail).append('\n');
            if (limit < details.size()) this.text.append("      ...\n");
        }
    }

    /** These changes need no work, so they only get a few lines. Just new and missing things are named, because they could deserve a part of their own. */
    private void describeInside(@NotNull List<SnapshotChange> changes) {
        if (changes.isEmpty()) return;
        this.text.append("\nINSIDE OF A PART: still belongs to it, only look if something new should be a part of its own\n");
        Map<String, List<SnapshotChange>> byPart = new TreeMap<>();
        for (SnapshotChange change : changes) byPart.computeIfAbsent(String.join(", ", this.partsOf(change)), key -> new ArrayList<>()).add(change);
        byPart.forEach((parts, list) -> {
            this.text.append("  ").append(parts).append('\n');
            List<SnapshotChange> others = new ArrayList<>();
            for (SnapshotChange change : list) {
                if (change.kind() == SnapshotChange.Kind.ADDED || change.kind() == SnapshotChange.Kind.REMOVED) this.text.append("      ").append(change.text()).append(": ").append(String.join(", ", summarize(change.details()))).append('\n');
                else others.add(change);
            }
            if (!others.isEmpty()) this.text.append("      ").append(others.stream().collect(Collectors.groupingBy(SnapshotChange::kind, TreeMap::new, Collectors.counting())).entrySet().stream().map(entry -> entry.getValue() + " " + entry.getKey().name().toLowerCase()).collect(Collectors.joining(", "))).append('\n');
        });
    }

    /** Joins equal lines, so eight new texts don't need eight lines. */
    private static List<String> summarize(@NotNull List<String> lines) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String line : lines) counts.merge(line.replaceFirst("^[+-] ", ""), 1, Integer::sum);
        return counts.entrySet().stream().map(entry -> entry.getValue() > 1 ? entry.getValue() + "x " + entry.getKey() : entry.getKey()).toList();
    }

}
