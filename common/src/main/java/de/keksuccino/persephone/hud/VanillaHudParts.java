package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.weave.VanillaHudMap;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * All parts of the HUD that come from Minecraft. They are the same on all mod loaders, and always exist. If another mod draws its own version of one, like other hearts, it's still the same part, so
 * changes for it also affect the new version.
 *
 * <pre>{@code
 * VanillaHudParts.BOSS_BARS.change(Identifier.fromNamespaceAndPath("mymod", "make_room")).moveBy(0, 20);
 * }</pre>
 *
 * <p>Don't confuse them with the constants of Fabric API and NeoForge. These are only IDs of layers, are different on both loaders, and often contain more than one thing.</p>
 */
public final class VanillaHudParts {

    private static final float HOTBAR_WIDTH = 182.0F;
    private static final float HOTBAR_HEIGHT = 22.0F;

    // ---------------------------------------- Whole screen ----------------------------------------

    /** The dark edges of the screen. Turns red near the world border. */
    public static final HudPart VIGNETTE = part("vignette");
    public static final HudPart SPYGLASS = part("spyglass");
    /** What armor shows in front of the camera, like the carved pumpkin. */
    public static final HudPart EQUIPMENT_OVERLAY = part("equipment_overlay");
    /** The ice at the edges while the player freezes. */
    public static final HudPart POWDER_SNOW = part("powder_snow");
    public static final HudPart PORTAL = part("portal");
    /** The green overlay of the nausea effect, which only exists if the distortion effects are turned down. */
    public static final HudPart NAUSEA = part("nausea");
    /** Makes the screen dark while the player sleeps. Also shows up while the HUD is hidden with F1. */
    public static final HudPart SLEEP = part("sleep");

    // ---------------------------------------- Crosshair ----------------------------------------

    public static final HudPart CROSSHAIR = part("crosshair");
    /** The attack indicator below the crosshair. Belongs to {@link #CROSSHAIR}. */
    public static final HudPart CROSSHAIR_ATTACK_INDICATOR = part("crosshair/attack_indicator");

    // ---------------------------------------- Hotbar area ----------------------------------------

    /**
     * The hotbar with everything that is right above it. It has no own content, so it's the easiest way to move or hide all of that together. Its area is always as wide
     * as the hotbar, so it doesn't jump when something shows up next to it, like the offhand slot.
     */
    public static final HudPart HOTBAR_AREA = part("hotbar_area");
    /** The slots with their items and the selection. Belongs to {@link #HOTBAR_AREA}, like all parts up to {@link #SPECTATOR_MENU_TEXT}. */
    public static final HudPart HOTBAR = part("hotbar");
    /** The slot of the offhand with its item. Belongs to {@link #HOTBAR}. */
    public static final HudPart HOTBAR_OFFHAND = part("hotbar/offhand");
    /** The attack indicator next to the hotbar. Belongs to {@link #HOTBAR}. */
    public static final HudPart HOTBAR_ATTACK_INDICATOR = part("hotbar/attack_indicator");
    /** The hearts of the player. */
    public static final HudPart HEALTH = part("health");
    public static final HudPart ARMOR = part("armor");
    public static final HudPart FOOD = part("food");
    /** The bubbles that show how much air the player has left. */
    public static final HudPart AIR = part("air");
    /** The hearts of what the player rides. */
    public static final HudPart VEHICLE_HEALTH = part("vehicle_health");
    /** The place right above the hotbar that the next three parts share. It has no own content. */
    public static final HudPart CONTEXTUAL_BAR = part("contextual_bar");
    /** The bar without the number. Belongs to {@link #CONTEXTUAL_BAR}. */
    public static final HudPart EXPERIENCE_BAR = part("contextual_bar/experience");
    /** The bar that shows where other players are. Belongs to {@link #CONTEXTUAL_BAR}. */
    public static final HudPart LOCATOR_BAR = part("contextual_bar/locator");
    /** The bar that shows how high a horse jumps. Belongs to {@link #CONTEXTUAL_BAR}. */
    public static final HudPart JUMP_BAR = part("contextual_bar/jump");
    /** The green number. */
    public static final HudPart EXPERIENCE_LEVEL = part("experience_level");
    /** The name that shows up after selecting another item. */
    public static final HudPart SELECTED_ITEM_NAME = part("selected_item_name");
    /** What spectators have instead of the hotbar. */
    public static final HudPart SPECTATOR_MENU = part("spectator_menu");
    public static final HudPart SPECTATOR_MENU_TEXT = part("spectator_menu/text");

    // ---------------------------------------- Everything else ----------------------------------------

    /** The icons of all active effects. Every effect is a child with an own ID, like {@code minecraft:effects/speed}. */
    public static final HudPart EFFECTS = part("effects");
    /** All boss bars with their names. Every bar is a child, starting with {@code minecraft:boss_bars/1} for the top one. */
    public static final HudPart BOSS_BARS = part("boss_bars");
    public static final HudPart SCOREBOARD = part("scoreboard");
    /** The message above the hotbar, like the name of a music disc. Don't confuse it with {@link #SELECTED_ITEM_NAME}. */
    public static final HudPart ACTION_BAR = part("action_bar");
    /** The big text in the center of the screen. */
    public static final HudPart TITLE = part("title");
    /** The text below the title. Don't confuse it with {@link #SOUND_SUBTITLES}. */
    public static final HudPart SUBTITLE = part("subtitle");
    /** The messages of the chat. Also moves the ones of the open chat, so they stay at the same place, but not the line to type in, which is a screen. Hiding it only works while the chat is closed. */
    public static final HudPart CHAT = part("chat");
    /** The list of all players that shows up while Tab is held. */
    public static final HudPart PLAYER_LIST = part("player_list");
    /** The texts that describe sounds. */
    public static final HudPart SOUND_SUBTITLES = part("sound_subtitles");
    /** The remaining time of the demo version. */
    public static final HudPart DEMO_TIMER = part("demo_timer");
    /** The text that shows up while the world gets saved. Also shows up while the HUD is hidden with F1. */
    public static final HudPart SAVING_INDICATOR = part("saving_indicator");
    /** Notifications like new advancements. They show up above screens. */
    public static final HudPart TOASTS = part("toasts");
    /** Everything that F3 shows. It shows up above screens. */
    public static final HudPart DEBUG_SCREEN = part("debug_screen");

    static {
        // These three move a bit all the time
        for (HudPart part : List.of(HEALTH, FOOD, AIR)) part.state.shakes = true;
        // Otherwise, the player would write into nothing
        CHAT.state.neededWhile = () -> Minecraft.getInstance().gui.screen() instanceof ChatScreen;
        // Without this, the area would jump to the side when something shows up next to the hotbar
        HOTBAR_AREA.state.fixedArea = (screenWidth, screenHeight, children) -> {
            float top = (children != null) ? Math.min(children.y(), screenHeight - HOTBAR_HEIGHT) : (screenHeight - HOTBAR_HEIGHT);
            return new GuiArea((screenWidth - HOTBAR_WIDTH) * 0.5F, top, HOTBAR_WIDTH, screenHeight - top);
        };
    }

    private VanillaHudParts() {
    }

    /** Calling this creates all of them. */
    static void load() {
    }

    @NotNull
    private static HudPart part(@NotNull String path) {
        String parent = VanillaHudMap.getParent(path);
        return PartRegistry.create(Identifier.withDefaultNamespace(path), HudPart.Origin.VANILLA, (parent != null) ? byPath(parent) : null);
    }

    @NotNull
    static HudPart byPath(@NotNull String path) {
        return PartRegistry.get(Identifier.withDefaultNamespace(path));
    }

}
