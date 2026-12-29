package de.keksuccino.persephone.rendering.icon;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.rendering.font.FontFile;
import de.keksuccino.persephone.rendering.font.SmoothFont;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A TTF, OTF or WOFF2 font that contains icons instead of letters, like Font Awesome, Bootstrap Icons or {@link MaterialIcons}.
 *
 * <pre>{@code
 * private static final IconFont ICONS = IconFont.of(Identifier.fromNamespaceAndPath("mymod", "font/icons.ttf"));
 * private static final Icon SAVE = ICONS.register("save", 0xF0C7);
 *
 * SAVE.render(graphics, x, y, 16, 16, 0xFFFFFFFF);
 * }</pre>
 *
 * <p>Instead of registering icons one by one, the builder can also get all names at once. The font works like every {@link SmoothFont}: it only loads when something draws an icon, frees its memory again when nobody needs it
 * anymore, and survives resource reloads. Create it once and keep it in a constant. Everything except for registering icons and preloading the font needs the main thread.</p>
 */
public final class IconFont {

    private static final Logger LOGGER = LogManager.getLogger();
    /** Icons are small, so hundreds of them fit into a texture of this size. */
    private static final int ATLAS_PAGE_SIZE = 512;

    /** Counts resource reloads, because resource packs can replace the files with the names. */
    private static int reloads;

    static {
        ClientHooks.RELOAD_START.register(() -> reloads++);
    }

    private final SmoothFont font;
    @Nullable
    private final Identifier styleId;
    @Nullable
    private final Identifier codepointsFile;
    private final Map<String, Icon> icons = Collections.synchronizedMap(new LinkedHashMap<>());
    private int readAtReload = -1;

    private IconFont(@NotNull Builder builder) {
        SmoothFont.Builder fontBuilder = SmoothFont.builder(builder.file).name(builder.name).centered(true).atlasPageSize(ATLAS_PAGE_SIZE);
        if (builder.styleId != null) fontBuilder.styleId(builder.styleId);
        this.font = fontBuilder.build();
        this.styleId = builder.styleId;
        this.codepointsFile = builder.codepointsFile;
        builder.names.forEach(this::register);
    }

    @NotNull
    public static IconFont of(@NotNull Identifier file) {
        return builder(FontFile.of(file)).styleId(file).build();
    }

    @NotNull
    public static Builder builder(@NotNull FontFile file) {
        return new Builder(Objects.requireNonNull(file));
    }

    /**
     * Gives a name to a character of the font. If the name already exists, the new icon replaces the old one.
     */
    @NotNull
    public Icon register(@NotNull String name, int codepoint) {
        Icon icon = new Icon(this, Objects.requireNonNull(name), codepoint);
        this.icons.put(name, icon);
        return icon;
    }

    /**
     * Names from {@link Builder#codepoints(Identifier)} only work after Minecraft loaded its resources.
     *
     * @return NULL if there is no icon with this name
     */
    @Nullable
    public Icon get(@NotNull String name) {
        this.readCodepoints();
        return this.icons.get(name);
    }

    /**
     * All icons that have a name.
     */
    @NotNull
    public Collection<Icon> getIcons() {
        this.readCodepoints();
        return Collections.unmodifiableCollection(this.icons.values());
    }

    private void readCodepoints() {
        if ((this.codepointsFile == null) || (this.readAtReload == reloads)) return;
        this.readAtReload = reloads;
        try (BufferedReader reader = Minecraft.getInstance().getResourceManager().openAsReader(this.codepointsFile)) {
            parseCodepoints(reader).forEach((name, codepoint) -> {
                Icon existing = this.icons.get(name);
                // Keeps the objects, so the ones that are already in use stay the same
                if ((existing == null) || (existing.getCodepoint() != codepoint)) this.register(name, codepoint);
            });
        } catch (IOException | UncheckedIOException ex) {
            LOGGER.error("[PERSEPHONE] Failed to read the names of the icons in '{}'!", this.codepointsFile, ex);
        }
    }

    /**
     * Reads the format Google uses for its icon fonts: one icon per line, with its name and its hexadecimal codepoint. Ignores empty lines and everything after a {@code #}.
     */
    @NotNull
    static Map<String, Integer> parseCodepoints(@NotNull BufferedReader reader) {
        Map<String, Integer> codepoints = new LinkedHashMap<>();
        reader.lines().map(line -> line.replaceFirst("#.*", "").strip()).filter(line -> !line.isEmpty()).forEach(line -> {
            String[] parts = line.split("\\s+");
            try {
                if (parts.length != 2) throw new NumberFormatException();
                int codepoint = Integer.parseInt(parts[1], 16);
                if (!Character.isValidCodePoint(codepoint)) throw new NumberFormatException();
                codepoints.put(parts[0], codepoint);
            } catch (NumberFormatException ex) {
                LOGGER.warn("[PERSEPHONE] Ignoring a line that is no icon: {}", line);
            }
        });
        return codepoints;
    }

    /**
     * The font the icons come from, for example to {@linkplain SmoothFont#preload() preload} it or to find out if it {@linkplain SmoothFont#hasFailed() failed to load}.
     */
    @NotNull
    public SmoothFont getFont() {
        return this.font;
    }

    /**
     * The font ID that text needs in its style to show icons of this font, see {@link Icon#toComponent()}.
     */
    @Nullable
    public Identifier getStyleId() {
        return this.styleId;
    }

    public static final class Builder {

        private final FontFile file;
        private final Map<String, Integer> names = new LinkedHashMap<>();
        private String name = "icons";
        @Nullable
        private Identifier styleId;
        @Nullable
        private Identifier codepointsFile;

        private Builder(@NotNull FontFile file) {
            this.file = file;
        }

        /**
         * Shows up in the log and in debug tools.
         */
        @NotNull
        public Builder name(@NotNull String name) {
            this.name = Objects.requireNonNull(name);
            return this;
        }

        /**
         * Needed to use the icons in text, see {@link Icon#toComponent()}.
         */
        @NotNull
        public Builder styleId(@NotNull Identifier styleId) {
            this.styleId = Objects.requireNonNull(styleId);
            return this;
        }

        /**
         * @param codepoints the characters of the icons, by their names
         */
        @NotNull
        public Builder names(@NotNull Map<String, Integer> codepoints) {
            this.names.putAll(codepoints);
            return this;
        }

        /**
         * Reads the names from a file in the assets when something needs them for the first time. Google has such files with the ending {@code .codepoints} for all of its icon fonts.
         * They contain one icon per line, like {@code home e88a}.
         */
        @NotNull
        public Builder codepoints(@NotNull Identifier file) {
            this.codepointsFile = Objects.requireNonNull(file);
            return this;
        }

        @NotNull
        public IconFont build() {
            return new IconFont(this);
        }

    }

}
