package de.keksuccino.persephone.placeholder.placeholders;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.input.KeyMappings;
import de.keksuccino.persephone.input.MouseInput;
import de.keksuccino.persephone.options.MinecraftOption;
import de.keksuccino.persephone.options.MinecraftOptions;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import de.keksuccino.persephone.placeholder.SimplePlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.client.LastWorldOrServerPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.client.WorldLoadProgressPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.gui.MousePositionPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.nbt.ClientNbtPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.nbt.ServerNbtPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.other.ClipboardPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.other.TextHeightPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.player.PlayerPlaceholders;
import de.keksuccino.persephone.placeholder.placeholders.server.ServerPlaceholders;
import de.keksuccino.persephone.placeholder.placeholders.world.WorldPlaceholders;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.system.Gpu;
import de.keksuccino.persephone.text.FormattingCodes;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * All placeholders of Persephone that only work on the client. Dedicated servers must never load this class.
 *
 * @see Placeholders
 */
public final class ClientPlaceholders {

    private static final Parameter OPTION = Parameter.builder("name", ParameterType.LOOKUP).lookup(ParameterLookups.MINECRAFT_OPTIONS).defaultValue("renderDistance").build();
    private static final Parameter KEYBIND = Parameter.builder("keybind", ParameterType.LOOKUP).lookup(ParameterLookups.KEYBINDS).defaultValue("key.jump").build();
    private static final Parameter MOUSE_BUTTON = Parameter.builder("mouse_button", ParameterType.CHOICE).options("left", "right").defaultValue("left").optional().build();

    // ---------------------------------------- Client ----------------------------------------

    public static final Placeholder MINECRAFT_OPTION_VALUE = builder("minecraft_option_value", Category.SYSTEM, ClientPlaceholders::getOptionValue).parameter(OPTION).mainThreadOnly().build();
    public static final Placeholder KEYBIND_KEY = builder("keybind_key", Category.INPUT, ClientPlaceholders::getKeybindKey).parameter(KEYBIND).mainThreadOnly().build();

    // ---------------------------------------- GUI ----------------------------------------

    public static final Placeholder SCREEN_WIDTH = builder("gui_width", Category.GUI, dps -> getScreenSize(screen -> screen.width)).legacyIdentifiers("guiwidth").mainThreadOnly().build();
    public static final Placeholder SCREEN_HEIGHT = builder("gui_height", Category.GUI, dps -> getScreenSize(screen -> screen.height)).legacyIdentifiers("guiheight").mainThreadOnly().build();
    public static final Placeholder MOUSE_POS_X = MousePositionPlaceholder.x();
    public static final Placeholder MOUSE_POS_Y = MousePositionPlaceholder.y();
    public static final Placeholder CLICKS_PER_SECOND = builder("clicks_per_second", Category.INPUT, ClientPlaceholders::getClicksPerSecond).parameter(MOUSE_BUTTON).build();
    public static final Placeholder GUI_SCALE = builder("gui_scale", Category.GUI, dps -> Integer.toString(Minecraft.getInstance().getWindow().getGuiScale())).legacyIdentifiers("guiscale").build();

    // ---------------------------------------- Other ----------------------------------------

    public static final Placeholder FPS = builder("fps", Category.SYSTEM, dps -> Integer.toString(Minecraft.getInstance().getFps())).legacyIdentifiers("drippy_fps").build();
    public static final Placeholder GPU_INFO = builder("gpu_info", Category.SYSTEM, dps -> Gpu.getName()).legacyIdentifiers("gpuinfo", "drippy_gpu_info").build();
    public static final Placeholder OPEN_GL_VERSION = builder("gl_ver", Category.SYSTEM, dps -> Gpu.getDriver()).legacyIdentifiers("glver", "drippy_opengl_version").build();
    public static final Placeholder TEXT_WIDTH = builder("text_width", Category.GUI, ClientPlaceholders::getTextWidth).parameter(SharedParameters.text("This is an example text.")).build();
    public static final Placeholder TEXT_HEIGHT = new TextHeightPlaceholder();
    public static final Placeholder CLIPBOARD_CONTENT = new ClipboardPlaceholder();

    private ClientPlaceholders() {
    }

    static void registerAll() {

        // Client
        register(MINECRAFT_OPTION_VALUE);
        register(KEYBIND_KEY);
        register(new WorldLoadProgressPlaceholder());
        register(new LastWorldOrServerPlaceholder());

        // GUI
        register(SCREEN_WIDTH);
        register(SCREEN_HEIGHT);
        register(MOUSE_POS_X);
        register(MOUSE_POS_Y);
        register(CLICKS_PER_SECOND);
        register(GUI_SCALE);

        // Other
        register(FPS);
        register(GPU_INFO);
        register(OPEN_GL_VERSION);
        register(TEXT_WIDTH);
        register(TEXT_HEIGHT);
        register(CLIPBOARD_CONTENT);

        // Player, server and world
        PlayerPlaceholders.registerAll();
        ServerPlaceholders.registerAll();
        WorldPlaceholders.registerAll();

        // Advanced
        register(new ClientNbtPlaceholder());
        register(new ServerNbtPlaceholder());

    }

    private static void register(@NotNull Placeholder placeholder) {
        PlaceholderRegistry.register(Persephone.MOD_ID, placeholder);
    }

    // ---------------------------------------- Values ----------------------------------------

    @NotNull
    private static SimplePlaceholder.Builder builder(@NotNull String id, @NotNull Category category, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
        return BuiltInPlaceholder.builder(id, category, replacement).clientOnly();
    }

    /**
     * Empty if there is no such option.
     */
    @Nullable
    private static String getOptionValue(@NotNull DeserializedPlaceholderString dps) {
        String name = dps.getValue(OPTION);
        if (name == null) return null;
        MinecraftOption option = MinecraftOptions.get(name);
        return (option != null) ? option.get() : "";
    }

    /**
     * The same text that the controls menu shows, so it also has key modifiers in it, like {@code Ctrl + G} on NeoForge. Empty if there is no such keybind.
     */
    @Nullable
    private static String getKeybindKey(@NotNull DeserializedPlaceholderString dps) {
        String name = dps.getValue(KEYBIND);
        if (name == null) return null;
        KeyMapping keyMapping = KeyMappings.find(name);
        return (keyMapping != null) ? keyMapping.getTranslatedKeyMessage().getString() : "";
    }

    /**
     * Returns 1 and not 0 without a screen, because calculations often divide by the size, and nothing can get divided by 0.
     */
    @NotNull
    private static String getScreenSize(@NotNull ToIntFunction<Screen> size) {
        // Doesn't exist yet while Minecraft starts
        Gui gui = Minecraft.getInstance().gui;
        Screen screen = (gui != null) ? gui.screen() : null;
        return (screen != null) ? Integer.toString(size.applyAsInt(screen)) : "1";
    }

    @NotNull
    private static String getClicksPerSecond(@NotNull DeserializedPlaceholderString dps) {
        return Integer.toString(MouseInput.getClicksPerSecond(dps.getChoice(MOUSE_BUTTON).equals("right") ? InputConstants.MOUSE_BUTTON_RIGHT : InputConstants.MOUSE_BUTTON_LEFT));
    }

    /**
     * Texts get their codes converted before they get rendered, so without doing it here too, the codes would count as visible characters.
     */
    @Nullable
    private static String getTextWidth(@NotNull DeserializedPlaceholderString dps) {
        String text = dps.getValue("text");
        return (text != null) ? Integer.toString(Minecraft.getInstance().font.width(FormattingCodes.fromAmpersands(text))) : null;
    }

}
