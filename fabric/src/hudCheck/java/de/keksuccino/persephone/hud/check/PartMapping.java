package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which methods of the game draw which part of the HUD. The tests create it from the map that the mod uses.
 */
record PartMapping(@NotNull List<Rule> rules) {

    /** Drawing that is no part on purpose, because only people who develop the game itself can turn it on. */
    static final List<String> IGNORED = List.of("MouseHandler.drawDebugMouseInfo", "Gui.renderActiveTextDebug");

    private static final Pattern LINE = Pattern.compile("(\\S+) draws (.+)");

    /**
     * Writes the mapping as text. So a report can name the parts even if the mod doesn't compile with a new version of the game yet.
     */
    @NotNull
    String toText() {
        StringBuilder text = new StringBuilder();
        for (Rule rule : this.rules) text.append(rule.owner).append('.').append(rule.methodName()).append(" draws ").append(rule.describeParts()).append('\n');
        return text.toString();
    }

    @NotNull
    static PartMapping parse(@NotNull String text) {
        List<Rule> rules = new ArrayList<>();
        for (String line : text.lines().toList()) {
            Matcher matcher = LINE.matcher(line);
            if (!matcher.matches() || line.startsWith("#")) continue;
            int method = matcher.group(1).lastIndexOf('.');
            rules.add(Rule.of(matcher.group(1).substring(0, method), matcher.group(1).substring(method + 1), List.of(matcher.group(2).split(", "))));
        }
        return new PartMapping(rules);
    }

    /**
     * Returns the rules for all methods with this class and name.
     */
    @NotNull
    List<Rule> getRules(@NotNull String method) {
        return this.rules.stream().filter(rule -> rule.method.equals(method)).toList();
    }

    /**
     * Returns the mapping how it has to look like after the game gave methods other names.
     */
    @NotNull
    PartMapping follow(@NotNull HudSnapshotDiff changes) {
        return new PartMapping(this.rules.stream().map(rule -> {
            String method = changes.newName(rule.method);
            return method.equals(rule.method) ? rule : new Rule("", method, rule.parts);
        }).toList());
    }

    /**
     * @param owner the full internal name of the class. Empty if nobody knows it.
     * @param method the class and name of the method, the way snapshots show it
     * @param parts the IDs of the parts. Everything in the method belongs to one of them.
     */
    record Rule(@NotNull String owner, @NotNull String method, @NotNull List<String> parts) {

        @NotNull
        static Rule of(@NotNull String owner, @NotNull String methodName, @NotNull List<String> parts) {
            return new Rule(owner, owner.substring(owner.lastIndexOf('/') + 1).replace('$', '.') + "." + methodName, parts);
        }

        @NotNull
        private String methodName() {
            return HudMethod.methodPart(this.method);
        }

        @NotNull
        String describeParts() {
            return String.join(", ", this.parts);
        }

    }

}
