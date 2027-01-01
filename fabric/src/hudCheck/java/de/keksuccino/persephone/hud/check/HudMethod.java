package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * One method of the game that draws a piece of the HUD.
 *
 * @param name The class, name and parameters, like {@code Hud.extractTitle(GuiGraphicsExtractor)}.
 * @param owner The full internal name of the class. Empty if the snapshot comes from a file.
 * @param steps Everything it does that has to do with drawing.
 */
record HudMethod(@NotNull String name, @NotNull String owner, @NotNull List<HudStep> steps) {

    /** The class and name without parameters. */
    @NotNull
    String shortName() {
        return shortName(this.name);
    }

    /** The class without the method. */
    @NotNull
    String className() {
        String shortName = this.shortName();
        return shortName.substring(0, shortName.lastIndexOf('.'));
    }

    /** Gets only the method from a class and name without parameters. */
    @NotNull
    static String methodPart(@NotNull String shortName) {
        return shortName.substring(shortName.lastIndexOf('.') + 1);
    }

    @NotNull
    static String shortName(@NotNull String name) {
        int parameters = name.indexOf('(');
        return parameters < 0 ? name : name.substring(0, parameters);
    }

    /** The steps that decide which things there are in the HUD. */
    @NotNull
    List<HudStep> structure() {
        return this.steps.stream().filter(step -> !step.isDetail()).toList();
    }

}
