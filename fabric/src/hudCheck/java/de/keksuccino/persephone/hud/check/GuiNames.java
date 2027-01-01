package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import java.util.List;

/**
 * The classes of the game that everything in the HUD gets drawn with.
 *
 * @param graphics The class with the draw methods, {@code GuiGraphicsExtractor}.
 * @param renderState The class that collects everything drawn in a frame, {@code GuiRenderState}.
 */
record GuiNames(@NotNull String graphics, @NotNull String renderState) {

    private static final List<String> GRAPHICS_NAMES = List.of("net/minecraft/client/gui/GuiGraphicsExtractor", "net/minecraft/client/gui/GuiGraphics");
    private static final List<String> RENDER_STATE_NAMES = List.of("net/minecraft/client/renderer/state/gui/GuiRenderState", "net/minecraft/client/gui/render/state/GuiRenderState");

    /** The code that brings a finished frame onto the screen. It uses the same classes, but doesn't decide what is in the HUD. */
    private static final String RENDERER_PACKAGE = "net/minecraft/client/gui/render/";

    /** Things that get drawn in the same place as the HUD, but are not part of it. */
    static final List<String> NOT_HUD = List.of("net/minecraft/client/gui/screens/Screen", "net/minecraft/client/gui/screens/Overlay");

    @NotNull
    static GuiNames find(@NotNull GameClasses classes) {
        return new GuiNames(findFirst(classes, GRAPHICS_NAMES), findFirst(classes, RENDER_STATE_NAMES));
    }

    private static String findFirst(@NotNull GameClasses classes, @NotNull List<String> names) {
        for (String name : names) {
            if (classes.get(name) != null) return name;
        }
        throw new IllegalStateException("The game has none of these classes anymore: " + names + ". Find out what replaced them, and add the new name to GuiNames.");
    }

    boolean isGraphics(@NotNull String owner) {
        return owner.equals(this.graphics) || owner.startsWith(this.graphics + "$");
    }

    /** Methods like {@code addText(GuiTextRenderState)}. They are the only way to get something into the picture of a frame. */
    boolean isSink(@NotNull String owner, @NotNull String descriptor) {
        if (!owner.equals(this.renderState)) return false;
        Type[] parameters = Type.getArgumentTypes(descriptor);
        return parameters.length == 1 && parameters[0].getSort() == Type.OBJECT && parameters[0].getInternalName().endsWith("RenderState");
    }

    /** If code in this class draws the GUI, and not just manages or renders what other code drew. */
    boolean canDraw(@NotNull String owner) {
        return !owner.startsWith(this.renderState) && !owner.startsWith(RENDERER_PACKAGE);
    }

    boolean isStratum(@NotNull String owner, @NotNull String name) {
        return (owner.equals(this.renderState) || owner.equals(this.graphics)) && (name.equals("nextStratum") || name.equals("blurBeforeThisStratum"));
    }

    boolean isNotHud(@NotNull GameClasses classes, @NotNull String owner) {
        ClassNode node = classes.get(owner);
        return node != null && NOT_HUD.stream().anyMatch(name -> classes.isSubclass(owner, name));
    }

}
