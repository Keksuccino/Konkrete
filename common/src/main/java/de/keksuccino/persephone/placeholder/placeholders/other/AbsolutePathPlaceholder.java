package de.keksuccino.persephone.placeholder.placeholders.other;

import com.google.common.base.Suppliers;
import de.keksuccino.persephone.file.MinecraftDirectories;
import de.keksuccino.persephone.file.PathUtils;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.FormattingCodes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.File;
import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * Turns a short path into the complete one. Only returns text and never reads the file, so all paths are allowed.
 */
public final class AbsolutePathPlaceholder extends BuiltInPlaceholder {

    private static final Parameter SHORT_PATH = Parameter.builder("short_path", ParameterType.FILE).defaultValue("config").optional().build();

    private final Supplier<String> gameDirectory;

    public AbsolutePathPlaceholder() {
        this(MinecraftDirectories::getGameDirectory);
    }

    AbsolutePathPlaceholder(@NotNull Supplier<Path> gameDirectory) {
        super("absolute_path", Category.FILES, PlaceholderAvailability.EVERYWHERE, SHORT_PATH);
        this.gameDirectory = Suppliers.memoize(() -> PathUtils.toPortableString(gameDirectory.get()));
    }

    /**
     * Paths that exist in the game directory always have {@code /} as separator. All others are relative to the working directory and have the separator of the system.
     */
    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String value = dps.getValue(SHORT_PATH);
        if (value == null) return null;
        String path = FormattingCodes.toAmpersands(value);
        String portablePath = path.replace('\\', '/');
        String directory = this.gameDirectory.get();
        String pathInGameDirectory = portablePath.startsWith(directory) ? portablePath : (directory + (portablePath.startsWith("/") ? "" : "/") + portablePath);
        return new File(pathInGameDirectory).exists() ? pathInGameDirectory : new File(path).getAbsolutePath();
    }

}
