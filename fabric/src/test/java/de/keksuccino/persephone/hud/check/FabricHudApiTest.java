package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.tree.ClassNode;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Warns if Fabric API gets other HUD elements, or draws them in another place of the game.<br>
 * NeoForge needs no test like this, because its layers are in the patched game, and so in the snapshot of its HUD.
 */
class FabricHudApiTest {

    private static final String PACKAGE = "net/fabricmc/fabric/";
    private static final String ELEMENTS = PACKAGE + "api/client/rendering/v1/hud/VanillaHudElements";

    @Test
    void elementsAndTheirPlacesAreStillTheSame() {
        Path jar = GameClasses.jarOf(ELEMENTS + ".class");
        Set<String> current = read(new GameClasses(List.of(jar, GameClasses.jarOf("net/minecraft/client/gui/Hud.class"))), TestGame.MINECRAFT.current());
        assertFalse(current.isEmpty());
        SnapshotFile file = new SnapshotFile("fabric_api.txt", jar.getFileName().toString().replace(".jar", ""), String.join("\n", current) + "\n");
        Set<String> saved = file.load().lines().filter(line -> !line.isBlank() && !line.startsWith("#")).collect(Collectors.toCollection(TreeSet::new));
        if (saved.equals(current)) return;
        String gone = saved.stream().filter(line -> !current.contains(line)).map(line -> "  - " + line + "\n").collect(Collectors.joining());
        String added = current.stream().filter(line -> !saved.contains(line)).map(line -> "  + " + line + "\n").collect(Collectors.joining());
        fail("The HUD elements of Fabric API changed " + file.versions() + ".\n\n" + gone + added + file.nextSteps());
    }

    private static Set<String> read(@NotNull GameClasses classes, @NotNull HudSnapshot hud) {
        Set<String> lines = new TreeSet<>();
        new Constants(classes).fieldsOf(ELEMENTS).forEach((name, value) -> lines.add("element " + name + " " + value.textures()));
        Set<String> hudClasses = hud.methods().values().stream().map(HudMethod::owner).collect(Collectors.toSet());
        for (ClassNode mixin : classes.all()) {
            if (!mixin.name.startsWith(PACKAGE)) continue;
            for (MixinHook hook : MixinHook.read(mixin)) {
                if (!hudClasses.contains(hook.targetClass())) continue;
                String place = hook.calledMethod(classes).isEmpty() ? hook.at() : hook.calledMethod(classes);
                String elements = hook.constants().stream().filter(constant -> constant.startsWith(ELEMENTS)).map(constant -> " for " + constant.substring(ELEMENTS.length() + 1)).collect(Collectors.joining());
                lines.add("hook " + classes.displayName(hook.targetClass()) + "." + hook.methodName() + (place.isEmpty() ? "" : " at " + place) + elements);
            }
        }
        return lines;
    }

}
