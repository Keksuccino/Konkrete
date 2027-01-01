package de.keksuccino.persephone.condition.conditions;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.condition.ConditionInstance;
import de.keksuccino.persephone.condition.NumberComparison;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.window.cursor.StandardCursor;
import net.minecraft.client.CameraType;
import org.jetbrains.annotations.NotNull;

/**
 * Ready-made methods for Persephone's conditions about the client, like the window, the screens, the input and the connection to a server. {@link Conditions} has all other ones.
 *
 * <p>They are always about the player in front of the screen. For players and levels of a server, they are never met, also if they are negated or if it's the server of a singleplayer world. Some of them, like the ones about the open
 * screen, only work in the main thread, and the same counts for them in all other threads, see {@link de.keksuccino.persephone.condition.Condition#canRunAsync()}. Everything else that {@link Conditions} says about its methods also counts
 * for the ones in here.</p>
 *
 * <p><b>Never use this class on dedicated servers</b>, because its methods have classes of the client in them. The conditions don't exist there either. Instances from files still load there, but they are never met, also if they are
 * negated. That only works if the file tells that they belong to Persephone, which is always the case if the client saved them. Without that, like in many files that people write by hand, they get
 * {@linkplain de.keksuccino.persephone.condition.ConditionResult#SKIPPED skipped}.</p>
 */
public final class ClientConditions {

    private ClientConditions() {
    }

    static void registerAll() {
        WindowConditions.registerAll();
        ScreenConditions.registerAll();
        InputConditions.registerAll();
        ServerConditions.registerAll();
    }

    // ---------------------------------------- Window ----------------------------------------

    /**
     * Is met while the window really is in fullscreen, no matter if it's the normal or the borderless one. Maximized windows don't count.
     */
    @NotNull
    public static ConditionInstance isFullscreen() {
        return BuiltInCondition.createInstance("is_fullscreen");
    }

    /**
     * Is met while the window has one of these widths. They are in real pixels, like {@link com.mojang.blaze3d.platform.Window#getWidth()}, and not in the units of the GUI, which depend on the GUI scale. On screens with a high
     * resolution, the window can have more pixels than the system tells.
     *
     * @param widths Without any, it's never met.
     */
    @NotNull
    public static ConditionInstance isWindowWidth(@NotNull int... widths) {
        return BuiltInCondition.createInstance("is_window_width", "width", ParameterSyntax.writeList(widths));
    }

    /**
     * Is met while the window has one of these heights. They are in real pixels, and not in the units of the GUI, see {@link #isWindowWidth(int...)}.
     *
     * @param heights Without any, it's never met.
     */
    @NotNull
    public static ConditionInstance isWindowHeight(@NotNull int... heights) {
        return BuiltInCondition.createInstance("is_window_height", "height", ParameterSyntax.writeList(heights));
    }

    /**
     * Is met while the window is wider than this. Exactly the same width isn't enough.
     *
     * @param width In real pixels, and not in the units of the GUI, see {@link #isWindowWidth(int...)}.
     */
    @NotNull
    public static ConditionInstance isWindowWidthBiggerThan(int width) {
        return BuiltInCondition.createInstance("is_window_width_bigger_than", "width", Integer.toString(width));
    }

    /**
     * Is met while the window is taller than this. Exactly the same height isn't enough.
     *
     * @param height In real pixels, and not in the units of the GUI, see {@link #isWindowWidth(int...)}.
     */
    @NotNull
    public static ConditionInstance isWindowHeightBiggerThan(int height) {
        return BuiltInCondition.createInstance("is_window_height_bigger_than", "height", Integer.toString(height));
    }

    /**
     * Is met while the comparison with the GUI scale is true, for example while the GUI scale is bigger than {@code scale}. It's the scale that the game really uses, so how many pixels of the window a unit of the GUI has. That can be
     * another one than in the video settings, for example if the window is too small for it.
     *
     * @param scale Vanilla only has whole numbers, but mods can also use something like {@code 1.5}, see {@link de.keksuccino.persephone.window.GuiScale}.
     */
    @NotNull
    public static ConditionInstance isGuiScale(@NotNull NumberComparison comparison, double scale) {
        return BuiltInCondition.createInstance("is_gui_scale", "mode", ParameterSyntax.write(comparison), "scale", ParameterSyntax.write(scale));
    }

    // ---------------------------------------- Screens ----------------------------------------

    /**
     * Is met while a screen is open, like the inventory, the chat or the title screen. Overlays, like the one that shows up while the game loads its resources, are no screens.
     */
    @NotNull
    public static ConditionInstance isAnyScreenOpen() {
        return BuiltInCondition.createInstance("is_any_screen_open");
    }

    /**
     * Is met while a screen with this title is open. Some screens have a title that the player can't see, and these count too.
     *
     * @param title The localization key of the title, like {@code options.title}, or its text. The key is the better choice if there is one, because the text changes with the language. Upper and lower case matter. Formatting codes in
     *              the title have to be in the text too, with {@code &} or {@code §}. It's never met for an empty text.
     */
    @NotNull
    public static ConditionInstance isScreenTitle(@NotNull String title) {
        return BuiltInCondition.createInstance("is_screen_title", "title", title);
    }

    /**
     * Is met while the debug overlay is visible, the one that opens with F3. Single lines that the player always shows don't count, like the FPS. It's not met while the HUD is hidden with F1, unless a screen is open, because the
     * overlay is visible again then.
     */
    @NotNull
    public static ConditionInstance isDebugOverlayEnabled() {
        return BuiltInCondition.createInstance("is_debug_overlay_enabled");
    }

    /**
     * Is met while the mouse cursor holds an item, like after clicking one in a chest to move it. Only knows screens that extend {@code AbstractContainerScreen}, like all inventories of vanilla.
     */
    @NotNull
    public static ConditionInstance isCursorHoldingInventoryItem() {
        return BuiltInCondition.createInstance("is_cursor_holding_inventory_item");
    }

    /**
     * Is met while the mouse is over a slot with an item in it. Empty slots don't count, and neither do slots that are only selected with the keyboard. Only knows screens that extend {@code AbstractContainerScreen}, like all
     * inventories of vanilla.
     */
    @NotNull
    public static ConditionInstance isItemHoveredInInventory() {
        return BuiltInCondition.createInstance("is_item_hovered_in_inventory");
    }

    /**
     * Is met while the mouse has this cursor, no matter if vanilla or a mod selected it. Cursors with an own image are none of these, and neither are the ones that mods set directly through SDL, like some embedded browsers do. If the
     * player turned off cursor changes in the options, vanilla only uses {@link StandardCursor#ARROW}. That's also the cursor while the mouse is hidden, like while walking around in a world.
     *
     * @param cursor Cursors that the system doesn't have count as {@link StandardCursor#ARROW}. Some systems show the same image for more than one of them, but these still count as different ones.
     */
    @NotNull
    public static ConditionInstance isActiveCursorType(@NotNull StandardCursor cursor) {
        return BuiltInCondition.createInstance("is_active_cursor_type", "type", ParameterSyntax.write(cursor));
    }

    /**
     * Is met while the player is in a world and plays in this perspective, which they can switch with F5.
     */
    @NotNull
    public static ConditionInstance isCameraPerspective(@NotNull CameraType perspective) {
        return BuiltInCondition.createInstance("is_camera_perspective", "perspective", ParameterSyntax.write(perspective));
    }

    /**
     * Is met while this resource pack is enabled. Packs that are only installed don't count.
     *
     * @param pack The ID of the pack, or its title from the resource pack menu. Packs in the resource pack folder have {@code file/} and the name of their file as ID, like {@code file/My Pack.zip}. For packs of the game and of mods,
     *             like {@code programmer_art}, the ID is the better choice, because their titles can change with the language. Upper and lower case don't matter.
     */
    @NotNull
    public static ConditionInstance isResourcePackEnabled(@NotNull String pack) {
        return BuiltInCondition.createInstance("is_resource_pack_enabled", "pack", pack);
    }

    // ---------------------------------------- Input ----------------------------------------

    /**
     * Is met while the key or mouse button is held, also while a screen is open. Keys that only get pressed by code don't count, and nothing counts as held while the window has no focus.
     *
     * <p>Keys are positions on the keyboard, with the names from a US one. So {@link InputConstants#KEY_Z} is the key with the Y on it on a German keyboard.</p>
     *
     * @param key For example {@code InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_G)}. If it's the key of a keybind, the condition doesn't notice when the player changes the keybind later. Keys that Minecraft has no real
     *            name for, like {@code key.keyboard.400}, are never held.
     * @throws IllegalArgumentException If it's {@link InputConstants#UNKNOWN}, which keybinds without a key have.
     */
    @NotNull
    public static ConditionInstance isKeyPressed(@NotNull InputConstants.Key key) {
        if (key.equals(InputConstants.UNKNOWN)) throw new IllegalArgumentException("The unknown key can never be pressed. Keybinds have it if the player didn't set a key for them.");
        return isKeyPressed(key.getName());
    }

    /**
     * @param keyName The {@linkplain InputConstants.Key#getName() name} of a key or mouse button, like {@code key.keyboard.g} or {@code key.mouse.left}. {@link de.keksuccino.persephone.parameter.ParameterLookups#KEYS} has all of them.
     *                Names that don't exist are never held, and neither are the numbers of keys.
     * @see #isKeyPressed(InputConstants.Key)
     */
    @NotNull
    public static ConditionInstance isKeyPressed(@NotNull String keyName) {
        return BuiltInCondition.createInstance("is_key_pressed", "key", keyName);
    }

    /**
     * Is met while the left mouse button is held, no matter where the mouse is and if a screen or a mod uses the click. If the window loses its focus, the button counts as released until the next click.
     */
    @NotNull
    public static ConditionInstance isLeftMouseButtonPressed() {
        return BuiltInCondition.createInstance("is_mouse_button_pressed", "button", "left");
    }

    /**
     * Is met while the right mouse button is held. Works like {@link #isLeftMouseButtonPressed()}.
     */
    @NotNull
    public static ConditionInstance isRightMouseButtonPressed() {
        return BuiltInCondition.createInstance("is_mouse_button_pressed", "button", "right");
    }

    /**
     * Is met while the middle mouse button is held. Works like {@link #isLeftMouseButtonPressed()}.
     */
    @NotNull
    public static ConditionInstance isMiddleMouseButtonPressed() {
        return BuiltInCondition.createInstance("is_mouse_button_pressed", "button", "middle");
    }

    // ---------------------------------------- Singleplayer and Servers ----------------------------------------

    /**
     * Is met while the player is in a local world that isn't open to LAN. Outside of worlds, neither this nor {@link #isMultiplayer()} is met, so they aren't the exact opposite of each other.
     */
    @NotNull
    public static ConditionInstance isSingleplayer() {
        return BuiltInCondition.createInstance("is_singleplayer");
    }

    /**
     * Is met while the player is on a server, or in a world that is open to LAN, also if it's their own one. Never met outside of worlds.
     */
    @NotNull
    public static ConditionInstance isMultiplayer() {
        return BuiltInCondition.createInstance("is_multiplayer");
    }

    /**
     * Is met while the player is on the server with this address. Only the address that they used for joining counts, so the domain and the IP of the same server are different, and it stays the same if the server sends them to another
     * one. Never met in their own worlds, also if these are open to LAN.
     *
     * @param address Like {@code mc.example.com} or {@code mc.example.com:25570}. Without a port, all ports of the server count. Upper and lower case don't matter.
     */
    @NotNull
    public static ConditionInstance isServerIp(@NotNull String address) {
        return BuiltInCondition.createInstance("is_server_ip", "address", address);
    }

    /**
     * Is met while the server answers pings. The player doesn't have to be on it.
     *
     * <p>The server gets pinged in the background every 30 seconds, but only as long as something asks for it. So it's not met until the first answer is there, and the result can be outdated after a longer break. If the condition is
     * negated, it's met until the first answer, also if the server is online.</p>
     *
     * @param address Like in the server list, with or without a port.
     */
    @NotNull
    public static ConditionInstance isServerOnline(@NotNull String address) {
        return BuiltInCondition.createInstance("is_server_online", "address", address);
    }

}
