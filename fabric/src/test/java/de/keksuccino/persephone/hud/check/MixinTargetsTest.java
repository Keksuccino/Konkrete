package de.keksuccino.persephone.hud.check;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Checks that everything the client mixins hook into still exists, without starting the game. */
class MixinTargetsTest {

    /** Hooks that name the methods of both loaders, because a loader moved the code. One of them is enough. */
    private static final Set<String> DIFFERENT_PER_LOADER = Set.of("MixinSoundEngine.after_getAttenuationDistance_in_play_Persephone");

    @ParameterizedTest
    @EnumSource
    void everyPlaceStillExists(TestGame game) {
        GameClasses classes = game.classes();
        Map<String, List<String>> problems = new TreeMap<>();
        Set<String> foundSomewhere = new HashSet<>();
        for (MixinHook hook : TestGame.mixins().stream().flatMap(mixin -> MixinHook.read(mixin).stream()).filter(hook -> GameClasses.isClientClass(hook.targetClass())).toList()) {
            String handler = classes.displayName(hook.mixin()) + "." + hook.handler();
            String problem = hook.findProblem(classes);
            if (problem != null) {
                problems.computeIfAbsent(handler, ignored -> new ArrayList<>()).add(handler + ": " + problem);
            } else {
                foundSomewhere.add(handler);
            }
        }
        for (String handler : DIFFERENT_PER_LOADER) {
            if (foundSomewhere.contains(handler)) problems.remove(handler);
        }
        assertEquals("", problems.values().stream().flatMap(List::stream).collect(Collectors.joining("\n")));
    }

}
