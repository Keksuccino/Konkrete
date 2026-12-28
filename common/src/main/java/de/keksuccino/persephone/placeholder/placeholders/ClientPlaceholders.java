package de.keksuccino.persephone.placeholder.placeholders;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.input.KeyMappings;
import de.keksuccino.persephone.input.MouseInput;
import de.keksuccino.persephone.options.MinecraftOption;
import de.keksuccino.persephone.options.MinecraftOptions;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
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

    // ---------------------------------------- Client ----------------------------------------

    public static final Placeholder MINECRAFT_OPTION_VALUE = builder("minecraft_option_value", PlaceholderCategory.CLIENT, ClientPlaceholders::getOptionValue).value("name", "option_name").mainThreadOnly().build();
    public static final Placeholder KEYBIND_KEY = builder("keybind_key", PlaceholderCategory.CLIENT, ClientPlaceholders::getKeybindKey).value("keybind", "key.jump").mainThreadOnly().build();

    // ---------------------------------------- GUI ----------------------------------------

    public static final Placeholder SCREEN_WIDTH = builder("guiwidth", PlaceholderCategory.GUI, dps -> getScreenSize(screen -> screen.width)).mainThreadOnly().build();
    public static final Placeholder SCREEN_HEIGHT = builder("guiheight", PlaceholderCategory.GUI, dps -> getScreenSize(screen -> screen.height)).mainThreadOnly().build();
    public static final Placeholder MOUSE_POS_X = MousePositionPlaceholder.x();
    public static final Placeholder MOUSE_POS_Y = MousePositionPlaceholder.y();
    public static final Placeholder CLICKS_PER_SECOND = builder("clicks_per_second", PlaceholderCategory.GUI, ClientPlaceholders::getClicksPerSecond).value("mouse_button", "left").build();
    public static final Placeholder GUI_SCALE = builder("guiscale", PlaceholderCategory.GUI, dps -> Integer.toString(Minecraft.getInstance().getWindow().getGuiScale())).build();

    // ---------------------------------------- Other ----------------------------------------

    public static final Placeholder FPS = builder("fps", PlaceholderCategory.OTHER, dps -> Integer.toString(Minecraft.getInstance().getFps())).alternativeIdentifier("drippy_fps").build();
    public static final Placeholder GPU_INFO = builder("gpuinfo", PlaceholderCategory.OTHER, dps -> Gpu.getName()).alternativeIdentifier("drippy_gpu_info").build();
    public static final Placeholder OPEN_GL_VERSION = builder("glver", PlaceholderCategory.OTHER, dps -> Gpu.getDriver()).alternativeIdentifier("drippy_opengl_version").build();
    public static final Placeholder TEXT_WIDTH = builder("text_width", PlaceholderCategory.OTHER, ClientPlaceholders::getTextWidth).value("text", "This is an example text.").build();
    public static final Placeholder TEXT_HEIGHT = new TextHeightPlaceholder();
    public static final Placeholder CLIPBOARD_CONTENT = new ClipboardPlaceholder();

    private ClientPlaceholders() {
    }

    static void registerAll() {

        // Client
        PlaceholderRegistry.register(MINECRAFT_OPTION_VALUE);
        PlaceholderRegistry.register(KEYBIND_KEY);
        PlaceholderRegistry.register(new WorldLoadProgressPlaceholder());
        PlaceholderRegistry.register(new LastWorldOrServerPlaceholder());

        // GUI
        PlaceholderRegistry.register(SCREEN_WIDTH);
        PlaceholderRegistry.register(SCREEN_HEIGHT);
        PlaceholderRegistry.register(MOUSE_POS_X);
        PlaceholderRegistry.register(MOUSE_POS_Y);
        PlaceholderRegistry.register(CLICKS_PER_SECOND);
        PlaceholderRegistry.register(GUI_SCALE);

        // Other
        PlaceholderRegistry.register(FPS);
        PlaceholderRegistry.register(GPU_INFO);
        PlaceholderRegistry.register(OPEN_GL_VERSION);
        PlaceholderRegistry.register(TEXT_WIDTH);
        PlaceholderRegistry.register(TEXT_HEIGHT);
        PlaceholderRegistry.register(CLIPBOARD_CONTENT);

        // Player, server and world
        PlayerPlaceholders.registerAll();
        ServerPlaceholders.registerAll();
        WorldPlaceholders.registerAll();

        // Advanced
        PlaceholderRegistry.register(new ClientNbtPlaceholder());
        PlaceholderRegistry.register(new ServerNbtPlaceholder());

    }

    // ---------------------------------------- Values ----------------------------------------

    @NotNull
    private static SimplePlaceholder.Builder builder(@NotNull String id, @NotNull PlaceholderCategory category, @NotNull Function<DeserializedPlaceholderString, String> replacement) {
        return BuiltInPlaceholder.builder(id, category, replacement).clientOnly();
    }

    /**
     * Empty if there is no such option.
     */
    @Nullable
    private static String getOptionValue(@NotNull DeserializedPlaceholderString dps) {
        String name = dps.getValue("name");
        if (name == null) return null;
        MinecraftOption option = MinecraftOptions.get(name);
        return (option != null) ? option.get() : "";
    }

    /**
     * The same text that the controls menu shows, so it also has key modifiers in it, like {@code Ctrl + G} on NeoForge. Empty if there is no such keybind.
     */
    @Nullable
    private static String getKeybindKey(@NotNull DeserializedPlaceholderString dps) {
        String name = dps.getValue("keybind");
        if (name == null) return null;
        KeyMapping keyMapping = KeyMappings.find(name);
        return (keyMapping != null) ? keyMapping.getTranslatedKeyMessage().getString() : "";
    }

    @NotNull
    private static String getScreenSize(@NotNull ToIntFunction<Screen> size) {
        // Doesn't exist yet while Minecraft starts
        Gui gui = Minecraft.getInstance().gui;
        Screen screen = (gui != null) ? gui.screen() : null;
        return (screen != null) ? Integer.toString(size.applyAsInt(screen)) : "1";
    }

    @NotNull
    private static String getClicksPerSecond(@NotNull DeserializedPlaceholderString dps) {
        return Integer.toString(MouseInput.getClicksPerSecond("right".equalsIgnoreCase(dps.getValue("mouse_button")) ? InputConstants.MOUSE_BUTTON_RIGHT : InputConstants.MOUSE_BUTTON_LEFT));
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
