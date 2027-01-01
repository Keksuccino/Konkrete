package de.keksuccino.persephone.hud;

import net.minecraft.client.gui.components.Renderable;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Everything that is in the HUD: the hotbar, the hearts and all other things of Minecraft, and everything that mods add to it. All parts work the same way. They can be found, measured, moved, scaled,
 * rotated, faded and hidden, also if the mod that draws them knows nothing about that. Only exists on the client.
 *
 * <pre>{@code
 * // Hides the hotbar as long as the rule is TRUE
 * VanillaHudParts.HOTBAR.change(Identifier.fromNamespaceAndPath("mymod", "hide_hotbar")).hide().activeWhen(() -> this.hotbarHidden);
 * // Adds a clock that other mods can move, scale and hide
 * HudParts.add(Identifier.fromNamespaceAndPath("mymod", "clock"), graphics -> graphics.text(Minecraft.getInstance().font, getTime(), 0, 0, -1)).at(GuiAnchor.TOP_RIGHT, -5, 5);
 * // Finds something of another mod
 * HudPart minimap = HudParts.get(Identifier.fromNamespaceAndPath("xaerominimap", "minimap"));
 * if (minimap.isVisible()) this.drawBelow(minimap.getBounds());
 * }</pre>
 *
 * <p>There are only three classes to know:</p>
 * <ul>
 *     <li>{@link HudPart} is one thing in the HUD. It tells where the thing is, if it's visible and which mod it belongs to. The parts of Minecraft are constants in {@link VanillaHudParts}.</li>
 *     <li>{@link HudChange} is what one mod wants to be different about a part. All changes of all mods get combined, and as soon as one gets removed, the part looks like it never existed.</li>
 *     <li>{@link CustomHudPart} is a part that a mod adds with {@link #add(Identifier, Renderable)}.</li>
 * </ul>
 *
 * <p>Every part has an ID that starts with the ID of its mod, like {@code minecraft:hotbar} or {@code xaerominimap:minimap}. It stays the same after a restart, so it can be saved. This is where the
 * parts of other mods come from:</p>
 * <ul>
 *     <li><b>Mods that use Persephone</b> add them with {@link #add(Identifier, Renderable)}.</li>
 *     <li><b>Mods with a HUD file</b> describe their parts in {@code assets/<mod ID>/persephone/hud.json}. They don't need Persephone for that.</li>
 *     <li><b>HUD layers</b> that mods register with Fabric API or NeoForge become parts on their own.</li>
 *     <li><b>Everything else</b> gets found as soon as it shows up for the first time. Its ID can change when the mod gets updated, because Persephone can only guess what belongs together. See
 *     {@link HudPart.Origin#GUESSED}.</li>
 * </ul>
 *
 * <p>While a screen of a mod is open, the parts of this mod show up without any changes, so players can still use the editor of a HUD mod to move its things. This isn't the case for screens with an
 * inventory, and for parts that got added with {@link #add(Identifier, Renderable)}, because these have nothing to do with such an editor.</p>
 *
 * <p>Parts and changes can get created in every thread, for example while mods load. Everything else has to happen in the main thread. All positions and sizes are in GUI units of the screen.</p>
 */
public final class HudParts {

    static {
        PartLoader.load();
    }

    private HudParts() {
    }

    /**
     * Returns the part with this ID. <b>It doesn't have to exist</b>, see {@link HudPart#exists()}. So the result can be kept in a constant, and changes for it wait until the part shows up, no matter if
     * that's later in the game or after the player installed the mod. Always returns the same object for the same ID.
     */
    @NotNull
    public static HudPart get(@NotNull Identifier id) {
        return PartRegistry.get(id);
    }

    /**
     * Returns all parts that exist, from the bottom one to the top one, also the ones that are invisible right now. The list never changes, so get a new one to see changes.
     */
    @NotNull
    public static List<HudPart> getAll() {
        return PartRegistry.getAll().stream().sorted(HudPart.DRAW_ORDER).toList();
    }

    /**
     * Returns all parts of a mod, or of Minecraft if the ID is {@code minecraft}. Works like {@link #getAll()}.
     */
    @NotNull
    public static List<HudPart> getAll(@NotNull String modId) {
        return PartRegistry.getAll().stream().filter(part -> part.getModId().equals(modId)).sorted(HudPart.DRAW_ORDER).toList();
    }

    /**
     * Returns the top visible part at a point of the screen, for example the one below the mouse. Ignores parts that cover the whole screen, see {@link HudPart#isFullscreen()}.
     *
     * @return NULL if there is none.
     */
    @Nullable
    public static HudPart getAt(double x, double y) {
        return PartRegistry.getAll().stream().filter(part -> part.state.hasOwnContent() && part.isVisible() && !part.isFullscreen() && part.contains(x, y)).max(HudPart.DRAW_ORDER).orElse(null);
    }

    /**
     * Adds a part to the HUD, which is below the chat and above everything else. All other mods can find, move and change it from now on, without any code for that in your mod.
     *
     * <p>Like in every other HUD code, the renderable can draw wherever it wants. But it's easier to draw at 0, 0 and to call {@link CustomHudPart#at} on the result.</p>
     *
     * @param id Has to be unique, and its namespace has to be the ID of your mod. Players save changes for it, so never rename it without {@link CustomHudPart#renamedFrom(Identifier)}.
     * @throws IllegalArgumentException If a mod already added a part with this ID.
     */
    @NotNull
    public static CustomHudPart add(@NotNull Identifier id, @NotNull Renderable renderable) {
        return CustomHudPart.create(id, renderable);
    }

    /**
     * Changes all parts that match the filter, also the ones that only show up later. Every part gets changed on its own, so a scale doesn't move them apart. Everything else is the same as for
     * {@link HudPart#change(Identifier)}.
     *
     * <pre>{@code
     * // Only leaves the chat and the crosshair
     * HudParts.changeAll(Identifier.fromNamespaceAndPath("mymod", "cinematic"), part -> (part != VanillaHudParts.CHAT) && (part != VanillaHudParts.CROSSHAIR)).hide().activeWhen(() -> cinematic);
     * }</pre>
     *
     * @param changeId If there already is a change with this ID for a filter, it gets returned with the new filter.
     * @param filter Gets asked once for every part, so the answer must not change later. Use {@link HudChange#activeWhen} for everything that changes. <b>Hiding a part also hides its children.</b> So to
     *               leave the hotbar visible, the filter also has to be FALSE for its parent {@link VanillaHudParts#HOTBAR_AREA}.
     */
    @NotNull
    public static HudChange changeAll(@NotNull Identifier changeId, @NotNull Predicate<? super HudPart> filter) {
        return PartRegistry.getChange(changeId, filter);
    }

    /**
     * Returns all changes that were made with this ID: one for every part it got used for, and one if it got used for {@link #changeAll}. The list never changes, so get a new one to see changes.
     */
    @NotNull
    public static List<HudChange> getChanges(@NotNull Identifier changeId) {
        return PartRegistry.getChanges().stream().filter(change -> change.getId().equals(changeId)).toList();
    }

    /**
     * Removes all changes that were made with this ID, for example to reset everything that a HUD editor did.
     */
    public static void removeChanges(@NotNull Identifier changeId) {
        getChanges(changeId).forEach(HudChange::remove);
    }

    /**
     * Calls the listener every time a new part shows up. <b>It doesn't get called for the parts that already exist</b>, so also go through {@link #getAll()} once.
     */
    @NotNull
    public static Listener onFound(@NotNull Consumer<? super HudPart> action) {
        return new Listener(PartRegistry.onFound(action));
    }

    /**
     * Calls the listener when the changes of a part are different than before, no matter which mod did that. Also counts if only the rule of a change says something else now. Runs at most
     * once per frame for every part, right before the HUD gets drawn. Animations only count when they start and when they are done.
     */
    @NotNull
    public static Listener onChange(@NotNull Consumer<? super HudPart> action) {
        return new Listener(PartRegistry.onChange(action));
    }

    /**
     * A registered listener. Nothing removes it on its own, so things that don't exist for the whole game, like screens, have to call {@link #remove()} when they are done.
     */
    public static final class Listener {

        private final Runnable remover;

        private Listener(@NotNull Runnable remover) {
            this.remover = remover;
        }

        /**
         * Does nothing if the listener is already removed.
         */
        public void remove() {
            this.remover.run();
        }

    }

}
