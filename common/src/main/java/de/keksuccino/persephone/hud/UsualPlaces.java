package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Map;
import java.util.TreeMap;

/**
 * Knows where Minecraft draws its parts. So HUD editors can show all of them from the start, also things that are only there sometimes, like boss bars. As soon as a part really gets drawn, nobody needs this anymore.
 */
final class UsualPlaces {

    /** All numbers are for this size, which is a normal window with a GUI scale of 2. {@link DrawnArea#moveToScreen} turns them into the ones for the real size. */
    private static final int SCREEN_WIDTH = 640;
    private static final int SCREEN_HEIGHT = 360;

    private static final Map<String, PartPlace> PLACES = new TreeMap<>();

    static {
        for (String part : new String[]{"vignette", "spyglass", "powder_snow", "equipment_overlay", "portal", "nausea", "sleep"}) add(part, 0, 0, SCREEN_WIDTH, SCREEN_HEIGHT);
        add("crosshair", 312, 172, 15, 15);
        add("crosshair/attack_indicator", 312, 189, 16, 4);

        // Hotbar area
        add("hotbar", 228, 337, 184, 23);
        add("hotbar/offhand", 200, 337, 29, 24);
        add("hotbar/attack_indicator", 417, 340, 18, 18);
        add("health", 229, 321, 81, 9);
        add("armor", 229, 311, 81, 9);
        add("food", 330, 321, 81, 9);
        add("air", 330, 311, 81, 9);
        add("vehicle_health", 330, 321, 81, 9);
        for (String bar : new String[]{"experience", "locator", "jump"}) add("contextual_bar/" + bar, 229, 331, 182, 5);
        add("experience_level", 313, 324, 14, 10);
        add("selected_item_name", 290, 301, 60, 9);
        add("spectator_menu", 228, 337, 184, 23);
        add("spectator_menu/text", 270, 325, 100, 9);
        add("action_bar", 246, 288, 148, 9);

        // Everything else
        add("effects", 615, 1, 24, 24);
        add("boss_bars", 229, 3, 182, 14);
        add("chat", 0, 275, 332, 46);
        add("scoreboard", 530, 140, 110, 55);
        add("title", 180, 140, 280, 36);
        add("subtitle", 234, 190, 172, 18);
        add("player_list", 274, 9, 92, 75);
        add("toasts", 480, 0, 160, 32);
        add("sound_subtitles", 505, 300, 135, 30);
        add("demo_timer", 530, 5, 105, 9);
        add("saving_indicator", 572, 346, 66, 9);
    }

    private UsualPlaces() {
    }

    private static void add(@NotNull String part, int x, int y, int width, int height) {
        PLACES.put(part, new PartPlace(x, y, width, height, SCREEN_WIDTH, SCREEN_HEIGHT));
    }

    static void apply() {
        PLACES.forEach((part, place) -> PartRegistry.get(Identifier.withDefaultNamespace(part)).state.setPlace(place));
    }

    /**
     * Returns the area around the place of a part and the places of everything that belongs to it.
     *
     * @return NULL if it has no place.
     */
    @Nullable
    static GuiArea getArea(@NotNull HudPart part, int screenWidth, int screenHeight) {
        GuiArea area = null;
        for (Map.Entry<String, PartPlace> place : PLACES.entrySet()) {
            if (!VanillaHudParts.byPath(place.getKey()).state.isPartOf(part.state)) continue;
            GuiArea next = place.getValue().moveToScreen(screenWidth, screenHeight);
            area = (area == null) ? next : PartState.union(area, next);
        }
        return area;
    }

    /**
     * Returns the places by the path of the ID of their part.
     */
    @NotNull
    static Map<String, PartPlace> getAll() {
        return PLACES;
    }

}
