package de.keksuccino.persephone.rendering.overlay;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * The slots of {@link ScreenOverlays} that are reserved for FancyMenu and its addon Drippy Loading Screen. <b>No other mod should ever change them</b>, so don't call {@code setOverlay},
 * {@code visibleWhen} or {@code inputWhen} on them, also not on the ones that are still empty. The mod they belong to would replace your overlay or lose its own one. Own overlays need their own slot,
 * for example from {@link ScreenOverlays#addOnTop(Identifier)}.
 *
 * <p>These mods show a lot of things above all screens that have to be in the right order, and mods that work together with them need to know where they are. That's why these slots always exist, also if
 * none of the mods is installed, and why nobody can remove them. They got added before all other slots, and the constants in here are in the same order, starting with the bottom one.</p>
 *
 * <p>The only thing that other mods can use them for is to find the right place for their own slot:</p>
 *
 * <pre>{@code
 * // Below everything that FancyMenu shows above the screen. Its browser is part of the screen, but its slot takes all clicks, so nothing below that slot would get any.
 * ScreenOverlays.addAbove(ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_BROWSER_INPUT, id);
 * // Above its windows and menu bars, but below its context menus and tooltips
 * ScreenOverlays.addBelow(ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_CONTEXT_MENUS, id);
 * }</pre>
 */
public final class ReservedOverlaySlots {

    private static final String FANCYMENU = "fancymenu";
    private static final String DRIPPY = "drippyloadingscreen";

    /** Has to be above the slots, because they add themselves to it. */
    private static final List<OverlaySlot> SLOTS = new ArrayList<>();

    /** <b>Reserved for FancyMenu, never use it.</b> The input of the browser that FancyMenu shows as decoration of a screen. The bottom one of these slots, so everything else gets the input first. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_BROWSER_INPUT = reserve(FANCYMENU, "browser_input");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later below its windows. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_1 = reserve(FANCYMENU, "reserved_1");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later below its windows. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_2 = reserve(FANCYMENU, "reserved_2");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later below its windows. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_3 = reserve(FANCYMENU, "reserved_3");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later below its windows. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_4 = reserve(FANCYMENU, "reserved_4");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later below its windows. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_5 = reserve(FANCYMENU, "reserved_5");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later below its windows. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_6 = reserve(FANCYMENU, "reserved_6");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later below its windows. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_7 = reserve(FANCYMENU, "reserved_7");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later below its windows. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_8 = reserve(FANCYMENU, "reserved_8");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later below its windows. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_9 = reserve(FANCYMENU, "reserved_9");
    /** <b>Reserved for Drippy Loading Screen, never use it.</b> The tab at the left side of the title screen that opens the menu of Drippy. Below everything that FancyMenu shows, except for its browser. */
    public static final OverlaySlot RESERVED_FOR_DRIPPY_EDIT_TAB = reserve(DRIPPY, "edit_tab");
    /** <b>Reserved for FancyMenu, never use it.</b> All windows of FancyMenu, like its file browser and its text editor. FancyMenu handles their order on its own, so they only need one slot together. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_PIP_WINDOWS = reserve(FANCYMENU, "pip_windows");
    /** <b>Reserved for FancyMenu, never use it.</b> The debug overlay of FancyMenu, which shows information about the open screen. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_DEBUG_OVERLAY = reserve(FANCYMENU, "debug_overlay");
    /** <b>Reserved for FancyMenu, never use it.</b> The menu bar that FancyMenu shows at the top of all screens. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_MENU_BAR = reserve(FANCYMENU, "menu_bar");
    /** <b>Reserved for FancyMenu, never use it.</b> The menu bar of the layout editor of FancyMenu, which replaces the normal one there. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_EDITOR_MENU_BAR = reserve(FANCYMENU, "editor_menu_bar");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its menu bars and its context menus. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_10 = reserve(FANCYMENU, "reserved_10");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its menu bars and its context menus. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_11 = reserve(FANCYMENU, "reserved_11");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its menu bars and its context menus. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_12 = reserve(FANCYMENU, "reserved_12");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its menu bars and its context menus. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_13 = reserve(FANCYMENU, "reserved_13");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its menu bars and its context menus. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_14 = reserve(FANCYMENU, "reserved_14");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its menu bars and its context menus. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_15 = reserve(FANCYMENU, "reserved_15");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its menu bars and its context menus. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_16 = reserve(FANCYMENU, "reserved_16");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its menu bars and its context menus. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_17 = reserve(FANCYMENU, "reserved_17");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its menu bars and its context menus. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_18 = reserve(FANCYMENU, "reserved_18");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its menu bars and its context menus. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_19 = reserve(FANCYMENU, "reserved_19");
    /** <b>Reserved for FancyMenu, never use it.</b> The context menus of FancyMenu, also the ones that its menu bars open. Has to be above both and above the windows. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_CONTEXT_MENUS = reserve(FANCYMENU, "context_menus");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its context menus and its tooltips. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_20 = reserve(FANCYMENU, "reserved_20");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its context menus and its tooltips. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_21 = reserve(FANCYMENU, "reserved_21");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its context menus and its tooltips. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_22 = reserve(FANCYMENU, "reserved_22");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its context menus and its tooltips. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_23 = reserve(FANCYMENU, "reserved_23");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its context menus and its tooltips. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_24 = reserve(FANCYMENU, "reserved_24");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its context menus and its tooltips. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_25 = reserve(FANCYMENU, "reserved_25");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its context menus and its tooltips. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_26 = reserve(FANCYMENU, "reserved_26");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its context menus and its tooltips. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_27 = reserve(FANCYMENU, "reserved_27");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its context menus and its tooltips. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_28 = reserve(FANCYMENU, "reserved_28");
    /** <b>Reserved for FancyMenu, never use it.</b> Still empty, for something that FancyMenu adds later between its context menus and its tooltips. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_29 = reserve(FANCYMENU, "reserved_29");
    /** <b>Reserved for FancyMenu, never use it.</b> The tooltips of FancyMenu. Always the top one of these slots. */
    public static final OverlaySlot RESERVED_FOR_FANCYMENU_TOOLTIPS = reserve(FANCYMENU, "tooltips");

    private ReservedOverlaySlots() {
    }

    /**
     * Only creates the slot. {@link ScreenOverlays} adds all of them at once, so this class never needs that one. Otherwise, the game could freeze if two threads use them for the first time in the same
     * moment, because each one would wait for the class that the other one loads.
     */
    @NotNull
    private static OverlaySlot reserve(@NotNull String modId, @NotNull String name) {
        OverlaySlot slot = new OverlaySlot(Identifier.fromNamespaceAndPath(modId, name), true);
        SLOTS.add(slot);
        return slot;
    }

    /**
     * Returns the slots in their order, starting with the bottom one.
     */
    @NotNull
    static List<OverlaySlot> getAll() {
        return List.copyOf(SLOTS);
    }

}
