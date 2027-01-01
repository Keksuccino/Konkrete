package de.keksuccino.persephone.condition.conditions;

import com.mojang.blaze3d.platform.cursor.CursorType;
import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.condition.SimpleCondition;
import de.keksuccino.persephone.condition.conditions.screen.EnabledResourcePacks;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.rendering.GuiUtils;
import de.keksuccino.persephone.text.FormattingCodes;
import de.keksuccino.persephone.window.cursor.MouseCursors;
import de.keksuccino.persephone.window.cursor.StandardCursor;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.NotNull;
import java.util.Map;
import java.util.function.BiPredicate;

/**
 * Conditions about screens and everything else the player sees. Only for the client.
 */
final class ScreenConditions {

    private static final Parameter TITLE = Parameter.builder("title", ParameterType.TEXT).lookup(ParameterLookups.LOCALIZATION_KEYS).defaultValue("options.title").build();
    private static final Parameter PACK = Parameter.builder("pack", ParameterType.LOOKUP).lookup(ParameterLookups.RESOURCE_PACKS).defaultValue("programmer_art").example("file/My Pack.zip").build();
    static final Parameter PERSPECTIVE = createEnumParameter("perspective", CameraType.values(), Map.of());
    static final Parameter CURSOR_TYPE = createEnumParameter("type", StandardCursor.values(), Map.of(StandardCursor.ARROW, "normal", StandardCursor.TEXT, "writing", StandardCursor.MOVE, "resize_all"));

    private static final EnabledResourcePacks RESOURCE_PACKS = new EnabledResourcePacks();

    private ScreenConditions() {
    }

    static void registerAll() {

        // Screens
        BuiltInCondition.register(builder("is_any_screen_open", Category.GUI, Availability.EVERYWHERE, (values, context) -> GuiUtils.getScreen() != null).mainThreadOnly().build());
        BuiltInCondition.register(builder("is_screen_title", Category.GUI, Availability.EVERYWHERE, (values, context) -> isScreenTitle(values)).parameter(TITLE).mainThreadOnly().legacyIdentifiers("is_menu_title").build());
        BuiltInCondition.register(builder("is_debug_overlay_enabled", Category.GUI, Availability.EVERYWHERE, (values, context) -> isDebugOverlayVisible()).mainThreadOnly().build());

        // Inventories
        BuiltInCondition.register(builder("is_cursor_holding_inventory_item", Category.PLAYER, Availability.WORLD, (values, context) -> isCursorHoldingItem()).mainThreadOnly().build());
        BuiltInCondition.register(builder("is_item_hovered_in_inventory", Category.PLAYER, Availability.WORLD, (values, context) -> isItemHovered()).mainThreadOnly().build());

        // Other
        BuiltInCondition.register(builder("is_active_cursor_type", Category.GUI, Availability.EVERYWHERE, (values, context) -> isActiveCursor(values)).parameter(CURSOR_TYPE).mainThreadOnly().build());
        BuiltInCondition.register(builder("is_camera_perspective", Category.PLAYER, Availability.WORLD, ScreenConditions::isCameraPerspective).parameter(PERSPECTIVE).build());
        BuiltInCondition.register(builder("is_resource_pack_enabled", Category.SYSTEM, Availability.EVERYWHERE, (values, context) -> RESOURCE_PACKS.contains(Minecraft.getInstance().getResourcePackRepository().getSelectedPacks(), values.getString(PACK))).parameter(PACK).build());

    }

    @NotNull
    private static SimpleCondition.Builder builder(@NotNull String id, @NotNull Category category, @NotNull Availability availability, @NotNull BiPredicate<ParameterValues, ConditionContext> check) {
        return BuiltInCondition.builder(id, category, availability, check).clientOnly();
    }

    // ---------------------------------------- Screens ----------------------------------------

    private static boolean isScreenTitle(@NotNull ParameterValues values) {
        Screen screen = GuiUtils.getScreen();
        return (screen != null) && isTitle(GuiUtils.getScreenTitle(screen), values.getString(TITLE));
    }

    /**
     * @param expected The localization key or the text of the title, which depends on the language of the game. Servers often have formatting codes in their titles, and people can only type the ones with {@code &}.
     */
    static boolean isTitle(@NotNull Component title, @NotNull String expected) {
        String text = expected.strip();
        if (text.isEmpty()) return false;
        if ((title.getContents() instanceof TranslatableContents contents) && contents.getKey().equals(text)) return true;
        return FormattingCodes.toAmpersands(title.getString()).strip().equals(FormattingCodes.toAmpersands(text));
    }

    /**
     * Doesn't use {@code DebugScreenOverlay#showDebugScreen()}, because that one also returns true without the overlay if the player always shows a single line of it, like the FPS.
     */
    private static boolean isDebugOverlayVisible() {
        Minecraft minecraft = Minecraft.getInstance();
        // Doesn't exist yet while Minecraft starts
        Gui gui = minecraft.gui;
        // Screens also show the overlay if the HUD is hidden
        return (gui != null) && minecraft.debugEntries.isOverlayVisible() && (!gui.hud.isHidden() || (gui.screen() != null));
    }

    // ---------------------------------------- Inventories ----------------------------------------

    private static boolean isCursorHoldingItem() {
        return (GuiUtils.getScreen() instanceof AbstractContainerScreen<?> screen) && !screen.getMenu().getCarried().isEmpty();
    }

    private static boolean isItemHovered() {
        Slot slot = GuiUtils.getHoveredSlot();
        return (slot != null) && slot.hasItem();
    }

    // ---------------------------------------- Other ----------------------------------------

    private static boolean isActiveCursor(@NotNull ParameterValues values) {
        CursorType type = MouseCursors.getActive();
        StandardCursor cursor = (type != null) ? StandardCursor.of(type) : null;
        return (cursor != null) && isPicked(values, CURSOR_TYPE, cursor);
    }

    /**
     * Works in every thread, because the perspective is a single value. The game keeps the last one after leaving a world.
     */
    private static boolean isCameraPerspective(@NotNull ParameterValues values, @NotNull ConditionContext context) {
        return (context.getLevel() != null) && isPicked(values, PERSPECTIVE, Minecraft.getInstance().options.getCameraType());
    }

    /**
     * Creates a parameter with the constants of an enum as options, in the same order and with lower case names, which {@link #isPicked} needs. The first one is the default.
     *
     * @param aliases Other names for some of the constants.
     */
    @NotNull
    private static <E extends Enum<E>> Parameter createEnumParameter(@NotNull String name, @NotNull E[] constants, @NotNull Map<E, String> aliases) {
        Parameter.Builder builder = Parameter.builder(name, ParameterType.CHOICE);
        for (E constant : constants) {
            String alias = aliases.get(constant);
            builder.option(ParameterSyntax.write(constant), (alias != null) ? new String[] {alias} : new String[0]);
        }
        return builder.defaultValue(ParameterSyntax.write(constants[0])).build();
    }

    /**
     * @param parameter Created with {@link #createEnumParameter}.
     * @return If the user picked this constant. Always false for values that are no option. Only a missing value gets replaced with the default one.
     */
    static boolean isPicked(@NotNull ParameterValues values, @NotNull Parameter parameter, @NotNull Enum<?> constant) {
        return parameter.getOptions().get(constant.ordinal()).value().equals(values.getValidChoice(parameter));
    }

}
