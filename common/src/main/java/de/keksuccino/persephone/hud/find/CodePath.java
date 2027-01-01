package de.keksuccino.persephone.hud.find;

import de.keksuccino.persephone.hud.trace.TraceInstance;
import de.keksuccino.persephone.hud.trace.TraceMarker;
import de.keksuccino.persephone.hud.trace.TraceNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * What a {@link TraceNode} says about the thing that gets drawn, without everything that can be different after a restart or because of other mods.
 *
 * @param modId the mod that draws
 * @param host the ID of what the code of the mod runs in, so a HUD layer like {@code mymod:clock}, or a part of Minecraft like {@code minecraft:food}. Empty if it's none of them
 * @param steps the methods of the mod, from the outermost to the innermost one. There is always at least one
 */
record CodePath(@NotNull String modId, @NotNull String host, @NotNull List<Step> steps) {

    /** These are on the way to nearly everything, and never draw something themselves. Gnetum only draws the finished picture of the HUD, which isn't a part of it. */
    private static final Pattern PLATFORM = Pattern.compile("minecraft|java|unknown|neoforge|fabricloader|fabric-.+|mixinextras|gnetum");
    /** Nobody gives a class or a method such a short name, except for tools that hide how a mod works. */
    private static final Pattern OBFUSCATED = Pattern.compile("^.{1,2}#|#.{1,2}$");

    /**
     * @param hostId returns the ID of the HUD layer or the part of Minecraft that a node stands for, or NULL if it's something else
     * @param dependsOn tells if the first mod needs the second one
     * @return NULL if no mod is involved.
     */
    @Nullable
    static CodePath of(@NotNull TraceNode node, @NotNull Function<? super TraceNode, String> hostId, @NotNull BiPredicate<? super String, ? super String> dependsOn) {
        List<TraceNode> modNodes = new ArrayList<>();
        String host = null;
        // Mods also draw with methods of Minecraft, so these only count as soon as there was a mod. From then on, only Minecraft matters, because there are mods that wrap the whole HUD.
        boolean inMinecraft = false;
        for (TraceNode n = node; (n.getParent() != null) && (host == null); n = n.getParent()) {
            TraceMarker marker = n.getMarker();
            switch (marker.kind()) {
                case MOD, MIXIN -> {
                    if (!inMinecraft && !PLATFORM.matcher(marker.modId()).matches()) modNodes.add(n);
                }
                case VANILLA -> {
                    inMinecraft = !modNodes.isEmpty();
                    if (inMinecraft) host = hostId.apply(n);
                }
                case SCOPE -> host = modNodes.isEmpty() ? null : hostId.apply(n);
                // Some mods change how everything gets drawn, for example all items. That always belongs to what gets drawn.
                case HELPER -> {
                    if (!inMinecraft && n.isHelper()) modNodes.clear();
                }
            }
        }
        if (modNodes.isEmpty()) return null;
        String modId = findOwner(modNodes, dependsOn);
        List<Step> steps = new ArrayList<>();
        for (TraceNode n : modNodes.reversed()) {
            if (!n.getMarker().modId().equals(modId)) continue;
            Step step = Step.of(n);
            // Things that are inside of each other can be as deep as they want
            if (steps.isEmpty() || !steps.getLast().equals(step)) steps.add(step);
        }
        return new CodePath(modId, Objects.requireNonNullElse(host, ""), List.copyOf(steps));
    }

    static boolean isVanillaPart(@NotNull String host) {
        return host.startsWith("minecraft:");
    }

    /**
     * True if it's a HUD layer that a mod registered.
     */
    static boolean isLayer(@NotNull String host) {
        return !host.isEmpty() && !isVanillaPart(host);
    }

    @NotNull
    static String removeNamespace(@NotNull String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    /**
     * Returns only the classes and methods of all steps.
     */
    @NotNull
    List<String> getCode() {
        return this.steps.stream().map(Step::code).toList();
    }

    /**
     * True if the names in the code mean nothing. They are also different after every update, and the same name can stand for something else then.
     */
    boolean isObfuscated() {
        return this.steps.stream().anyMatch(step -> OBFUSCATED.matcher(step.code).find());
    }

    /**
     * Many mods draw with the help of a library, and many libraries call the mods. So it's the innermost mod that isn't just there to help one of the others.
     */
    @NotNull
    private static String findOwner(@NotNull List<TraceNode> modNodes, @NotNull BiPredicate<? super String, ? super String> dependsOn) {
        List<String> modIds = modNodes.stream().map(n -> n.getMarker().modId()).distinct().toList();
        for (String modId : modIds) if (modIds.stream().noneMatch(other -> !other.equals(modId) && dependsOn.test(other, modId))) return modId;
        return modIds.getFirst();
    }

    /**
     * @param code the class and the method, like {@code ArmorHud#draw}
     * @param type the class of the object that the method belongs to, or NULL if it's the one that is already in {@code code}
     * @param name the ID of the object, or NULL if it has none
     * @param numbered true if there are more objects that look exactly the same, so only their order tells them apart
     */
    record Step(@NotNull String code, @Nullable String type, @Nullable String name, boolean numbered) {

        /** The shortest class name that isn't obfuscated, see {@link CodePath#isObfuscated()}. */
        private static final int MIN_TYPE_LENGTH = 3;
        /** Constants of enums that only exist to have a single object. */
        private static final Pattern NO_NAME = Pattern.compile("(?i)instance|default|none|null|empty|unknown");
        private static final Pattern ANONYMOUS_CLASS = Pattern.compile("\\$\\d+");
        private static final Pattern LAMBDAS = Pattern.compile("(#lambda\\d+)+$");
        /** Some tools put a number into the names of methods, like {@code render478757}. */
        private static final Pattern GENERATED_NUMBER = Pattern.compile("\\d{3,}");

        @NotNull
        private static Step of(@NotNull TraceNode node) {
            TraceMarker marker = node.getMarker();
            String className = ANONYMOUS_CLASS.matcher(marker.simpleClassName()).replaceAll("");
            // The number of a lambda changes as soon as the mod gets another one
            String method = GENERATED_NUMBER.matcher(LAMBDAS.matcher(marker.method()).replaceAll("~")).replaceAll("");
            TraceInstance instance = node.getInstance();
            if (instance == null) return new Step(className + "#" + method, null, null, false);
            String type = ANONYMOUS_CLASS.matcher(instance.simpleType()).replaceAll("");
            String name = ((instance.name() == null) || NO_NAME.matcher(instance.name()).matches()) ? null : instance.name();
            return new Step(className + "#" + method, (type.equals(className) || (type.length() < MIN_TYPE_LENGTH)) ? null : type, name, instance.number() > 0);
        }

    }

}
