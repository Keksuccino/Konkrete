package de.keksuccino.persephone.hud.weave;

import de.keksuccino.persephone.hud.check.TestGame;
import de.keksuccino.persephone.hud.trace.TraceMarker;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Some methods of the game draw more than one part, and only what a call uses for its arguments tells them apart. So this checks these rules against the real calls.
 */
class VanillaHudMapTest {

    @ParameterizedTest
    @EnumSource
    void rulesForSingleCallsFitToTheGame(@NotNull TestGame game) {
        List<String> problems = new ArrayList<>();
        VanillaHudMap.getRules().forEach((key, rules) -> {
            if (rules.stream().allMatch(rule -> rule.sources().isEmpty())) return;
            String className = key.substring(0, key.indexOf('#'));
            String method = key.substring(key.indexOf('#') + 1);
            List<TraceMarker.CallSite> sites = findCallSites(game, className, method);
            for (VanillaHudMap.Rule rule : rules) {
                if (!rule.sources().isEmpty() && sites.stream().noneMatch(site -> rule.partId().equals(VanillaHudMap.findPartOfCall(className, method, site.sources())))) problems.add(key + " doesn't use one of " + rule.sources() + " for " + rule.partId() + " anymore");
            }
            if (VanillaHudMap.findPartOfMethod(className, method) != null) return;
            for (TraceMarker.CallSite site : sites) {
                boolean mapped = (VanillaHudMap.findPartOfCall(className, method, site.sources()) != null) || (VanillaHudMap.findPartOfMethod(className, site.method()) != null);
                if (!mapped) problems.add(key + " calls " + site.method() + " with " + site.sources() + ", which is no part");
            }
        });
        assertEquals("", String.join("\n", problems));
    }

    @NotNull
    private static List<TraceMarker.CallSite> findCallSites(@NotNull TestGame game, @NotNull String className, @NotNull String method) {
        ClassNode type = game.readClass(className);
        VanillaCalls calls = VanillaCalls.of(type, new GraphicsTypes());
        return type.methods.stream().filter(other -> other.name.equals(method)).flatMap(other -> calls.getCallSites(other).stream()).toList();
    }

    /**
     * Otherwise, the methods get no markers in the game, and the rules never apply.
     */
    @Test
    void allClassesGetMarkers() {
        for (String key : VanillaHudMap.getRules().keySet()) assertTrue(HudWeaver.getHudClasses().contains(key.substring(0, key.indexOf('#')).replace('.', '/')), key);
    }

    /**
     * Without a constant in {@code VanillaHudParts}, a part doesn't exist in the game.
     */
    @Test
    void everyPartHasAConstant() throws IOException {
        ClassNode type = new ClassNode();
        new ClassReader("de.keksuccino.persephone.hud.VanillaHudParts").accept(type, ClassReader.SKIP_FRAMES);
        MethodNode initializer = type.methods.stream().filter(method -> method.name.equals("<clinit>")).findFirst().orElseThrow();
        Set<Object> ids = new TreeSet<>();
        for (AbstractInsnNode instruction : initializer.instructions) if (instruction instanceof LdcInsnNode constant && constant.cst instanceof String) ids.add(constant.cst);
        assertEquals(new TreeSet<Object>(VanillaHudMap.getParts()), ids);
    }

    @Test
    void parentsAndLayersAreKnownParts() {
        for (String part : VanillaHudMap.getParts()) {
            String parent = VanillaHudMap.getParent(part);
            assertTrue((parent == null) || VanillaHudMap.getParts().contains(parent), part);
        }
        for (String layer : List.of("food_bar", "food_level", "hotbar", "title_and_subtitle", "tab_list")) assertTrue(VanillaHudMap.getParts().contains(VanillaHudMap.getPartOfLayer(layer)), layer);
    }

}
