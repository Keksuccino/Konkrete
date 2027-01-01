package de.keksuccino.persephone.hud.check;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Checks that everything the client mixins hook into still exists, without starting the game. */
class MixinTargetsTest {

    @ParameterizedTest
    @EnumSource
    void everyPlaceStillExists(TestGame game) {
        GameClasses classes = game.classes();
        List<String> problems = TestGame.mixins().stream().flatMap(mixin -> MixinHook.read(mixin).stream())
                .filter(hook -> GameClasses.isClientClass(hook.targetClass()))
                .map(hook -> new String[] {classes.displayName(hook.mixin()) + "." + hook.handler(), hook.findProblem(classes)})
                .filter(problem -> problem[1] != null).map(problem -> problem[0] + ": " + problem[1]).toList();
        assertEquals("", String.join("\n", problems));
    }

}
