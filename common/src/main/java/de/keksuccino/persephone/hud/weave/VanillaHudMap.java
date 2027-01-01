package de.keksuccino.persephone.hud.weave;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tells which code of Minecraft draws which part of the HUD. This is the only place that has to change if Mojang changes the HUD, and the tests tell if that's the case.
 *
 * <p>Most parts have their own method. If one method draws more than one part, the fields and methods that a call uses for its arguments tell them apart, like {@code title} and {@code subtitle}. So nothing in
 * here depends on the order of the calls.</p>
 *
 * <p>This class doesn't use any class of Minecraft, so the tests can also use it for other versions of the game.</p>
 */
@ApiStatus.Internal
public final class VanillaHudMap {

    private static final String GUI = "net.minecraft.client.gui.";
    /** Draws the HUD, the screen and everything above it. */
    public static final String GUI_CLASS = GUI + "Gui";
    private static final String HUD = GUI + "Hud";
    private static final String SPECTATOR_GUI = GUI + "components.spectator.SpectatorGui";
    private static final String CONTEXTUAL_BARS = GUI + "contextualbar.";

    /** The rules of every method, by the name of the class and the method. */
    private static final Map<String, List<Rule>> RULES = new HashMap<>();
    /** All parts that always exist, from the bottom to the top. */
    private static final Set<String> PARTS = new LinkedHashSet<>();
    /** The parts that have a parent, with the ID of it. */
    private static final Map<String, String> PARENTS = new HashMap<>();
    /** What the HUD layers of Fabric API and NeoForge mainly contain. */
    private static final Map<String, String> LAYERS = new HashMap<>();

    static {

        // Whole screen
        add("vignette", HUD, "extractVignette");
        add("spyglass", HUD, "extractSpyglassOverlay");
        addCalls("powder_snow", HUD, "extractCameraOverlays", "POWDER_SNOW_OUTLINE_LOCATION");
        // NeoForge has the second call, which lets items of mods draw their own overlay
        addCalls("equipment_overlay", HUD, "extractCameraOverlays", "withPath", "getItemBySlot");
        add("portal", HUD, "extractPortalOverlay");
        add("nausea", HUD, "extractConfusionOverlay");
        add("sleep", HUD, "extractSleepOverlay");

        // Crosshair
        add("crosshair", HUD, "extractCrosshair");
        addCalls("crosshair/attack_indicator", HUD, "extractCrosshair", "CROSSHAIR_ATTACK_INDICATOR_FULL_SPRITE", "CROSSHAIR_ATTACK_INDICATOR_BACKGROUND_SPRITE", "CROSSHAIR_ATTACK_INDICATOR_PROGRESS_SPRITE");
        setParent("crosshair/attack_indicator", "crosshair");

        // Hotbar area
        PARTS.addAll(List.of("hotbar_area", "contextual_bar"));
        add("hotbar", HUD, "extractItemHotbar");
        addCalls("hotbar/offhand", HUD, "extractItemHotbar", "HOTBAR_OFFHAND_LEFT_SPRITE", "HOTBAR_OFFHAND_RIGHT_SPRITE", "getOffhandItem");
        addCalls("hotbar/attack_indicator", HUD, "extractItemHotbar", "HOTBAR_ATTACK_INDICATOR_BACKGROUND_SPRITE", "HOTBAR_ATTACK_INDICATOR_PROGRESS_SPRITE");
        add("health", HUD, "extractHearts");
        add("armor", HUD, "extractArmor");
        add("food", HUD, "extractFood");
        add("air", HUD, "extractAirBubbles");
        add("vehicle_health", HUD, "extractVehicleHealth");
        // The second method is empty in most of these, but mods draw there
        add("contextual_bar/experience", CONTEXTUAL_BARS + "ExperienceBar", "extractBackground", "extractRenderState");
        add("contextual_bar/locator", CONTEXTUAL_BARS + "LocatorBar", "extractBackground", "extractRenderState");
        add("contextual_bar/jump", CONTEXTUAL_BARS + "JumpableVehicleBar", "extractBackground", "extractRenderState");
        add("experience_level", CONTEXTUAL_BARS + "ContextualBar", "extractExperienceLevel");
        add("selected_item_name", HUD, "extractSelectedItemName");
        add("spectator_menu", SPECTATOR_GUI, "extractHotbar");
        add("spectator_menu/text", SPECTATOR_GUI, "extractAction");
        for (String id : List.of("hotbar", "health", "armor", "food", "air", "vehicle_health", "contextual_bar", "experience_level", "selected_item_name", "spectator_menu", "spectator_menu/text")) setParent(id, "hotbar_area");
        for (String id : List.of("hotbar/offhand", "hotbar/attack_indicator")) setParent(id, "hotbar");
        for (String id : List.of("contextual_bar/experience", "contextual_bar/locator", "contextual_bar/jump")) setParent(id, "contextual_bar");

        // Everything else
        add("effects", HUD, "extractEffects");
        add("boss_bars", GUI + "components.BossHealthOverlay", "extractRenderState");
        add("scoreboard", HUD, "extractScoreboardSidebar", "displayScoreboardSidebar");
        add("action_bar", HUD, "extractOverlayMessage");
        add("title", HUD, "extractTitle");
        addCalls("subtitle", HUD, "extractTitle", "subtitle");
        add("chat", GUI + "components.ChatComponent", "extractRenderState");
        add("player_list", GUI + "components.PlayerTabOverlay", "extractRenderState");
        add("sound_subtitles", GUI + "components.SubtitleOverlay", "extractRenderState");
        add("demo_timer", HUD, "extractDemoOverlay");
        add("saving_indicator", HUD, "extractSavingIndicator");
        add("toasts", GUI + "components.toasts.ToastManager", "extractRenderState");
        add("debug_screen", HUD, "extractDebugOverlay");

        // The first name is the one of Fabric API, and the second one the one of NeoForge
        addLayers("health", "health_bar", "player_health");
        addLayers("armor", "armor_bar", "armor_level");
        addLayers("food", "food_bar", "food_level");
        addLayers("air", "air_bar", "air_level");
        addLayers("vehicle_health", "mount_health", "vehicle_health");
        addLayers("contextual_bar", "info_bar", "contextual_info_bar", "info_bar_foreground", "contextual_info_bar_background");
        addLayers("selected_item_name", "held_item_tooltip", "selected_item_name");
        addLayers("spectator_menu/text", "spectator_tooltip");
        addLayers("effects", "mob_effects", "effects");
        addLayers("boss_bars", "boss_bar", "boss_overlay");
        addLayers("sleep", "sleep", "sleep_overlay");
        addLayers("demo_timer", "demo_timer", "demo_overlay");
        addLayers("scoreboard", "scoreboard", "scoreboard_sidebar");
        addLayers("action_bar", "overlay_message");
        addLayers("title", "title_and_subtitle", "title");
        addLayers("player_list", "player_list", "tab_list");
        addLayers("sound_subtitles", "subtitles", "subtitle_overlay");
        for (String id : List.of("crosshair", "hotbar", "experience_level", "spectator_menu", "chat")) addLayers(id, id);

    }

    private VanillaHudMap() {
    }

    /**
     * @param methods every one of them only draws this part, except for the calls from {@link #addCalls}
     */
    private static void add(@NotNull String partId, @NotNull String className, @NotNull String... methods) {
        for (String method : methods) addRule(className, method, new Rule(partId, Set.of()));
    }

    /**
     * For a part that shares its method with another one.
     *
     * @param sources a call belongs to the part if its arguments use one of these fields or methods
     */
    private static void addCalls(@NotNull String partId, @NotNull String className, @NotNull String method, @NotNull String... sources) {
        addRule(className, method, new Rule(partId, Set.of(sources)));
    }

    private static void addRule(@NotNull String className, @NotNull String method, @NotNull Rule rule) {
        RULES.computeIfAbsent(className + "#" + method, key -> new ArrayList<>()).add(rule);
        PARTS.add(rule.partId);
    }

    private static void addLayers(@NotNull String partId, @NotNull String... layers) {
        for (String layer : layers) LAYERS.put(layer, partId);
    }

    private static void setParent(@NotNull String partId, @NotNull String parentId) {
        PARENTS.put(partId, parentId);
    }

    /**
     * Finds the part that only has some calls of a method.
     *
     * @param sources the fields and methods that the arguments of the call use, see {@link de.keksuccino.persephone.hud.trace.TraceMarker.CallSite}. Empty if nobody knows.
     * @return The path of its ID, or NULL if the call isn't one of them.
     */
    @Nullable
    public static String findPartOfCall(@NotNull String className, @NotNull String method, @NotNull Set<String> sources) {
        if (sources.isEmpty()) return null;
        for (Rule rule : RULES.getOrDefault(className + "#" + method, List.of())) if (rule.sources.stream().anyMatch(sources::contains)) return rule.partId;
        return null;
    }

    /**
     * Finds the part that owns a whole method, except for the calls from {@link #findPartOfCall}.
     *
     * @return The path of its ID, or NULL if there is none.
     */
    @Nullable
    public static String findPartOfMethod(@NotNull String className, @NotNull String method) {
        for (Rule rule : RULES.getOrDefault(className + "#" + method, List.of())) if (rule.sources.isEmpty()) return rule.partId;
        return null;
    }

    /**
     * Returns the path of the ID of the parent, or NULL if the part has none.
     */
    @Nullable
    public static String getParent(@NotNull String partId) {
        return PARENTS.get(partId);
    }

    /**
     * Returns the paths of the IDs of all parts that always exist.
     */
    @NotNull
    public static Set<String> getParts() {
        return PARTS;
    }

    /**
     * Returns the part that a vanilla HUD layer of Fabric API or NeoForge mainly contains.
     *
     * @param layer the path of the ID of the layer, like {@code food_level}
     * @return NULL if it contains many different things, or if there is no such layer.
     */
    @Nullable
    public static String getPartOfLayer(@NotNull String layer) {
        return LAYERS.get(layer);
    }

    /**
     * All rules by the name of their class and method, like {@code net.minecraft.client.gui.Hud#extractFood}.
     */
    @NotNull
    public static Map<String, List<Rule>> getRules() {
        return RULES;
    }

    /**
     * @param sources empty if the part owns the whole method
     */
    public record Rule(@NotNull String partId, @NotNull Set<String> sources) {
    }

}
