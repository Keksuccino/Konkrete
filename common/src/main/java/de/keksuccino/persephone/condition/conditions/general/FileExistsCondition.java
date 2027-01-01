package de.keksuccino.persephone.condition.conditions.general;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.condition.conditions.BuiltInCondition;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.placeholder.FreshValuesScope;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFileCache;
import de.keksuccino.persephone.placeholder.placeholders.PlaceholderFiles;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.threading.RefreshingCache;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Objects;

/**
 * If there is a file or directory. Only finds what placeholders can read too, see {@link PlaceholderFiles}, so nobody can use it to look around on the computer.
 *
 * <p>While a path gets checked all the time, the drive gets accessed in the background, at most once per second. Only the first check, checks after a break, and the ones inside of a {@link FreshValuesScope} look at the drive
 * themselves. That's just one quick question to the operating system, and without it, things would show up for a moment that should be hidden because of the file.</p>
 */
@ApiStatus.Internal
public final class FileExistsCondition extends BuiltInCondition {

    private static final Parameter PATH = Parameter.builder("path", ParameterType.FILE).defaultValue("/options.txt").example("/config").build();
    private static final Duration REFRESH_INTERVAL = Duration.ofSeconds(1L);
    /** After a break, the last result could be completely wrong. */
    private static final Duration FORGET_AFTER = Duration.ofSeconds(3L);

    private final PlaceholderFileCache.PathResolver pathResolver;
    private final RefreshingCache<String, Boolean> results;

    public FileExistsCondition() {
        this(PlaceholderFiles::resolve, FORGET_AFTER);
    }

    FileExistsCondition(@NotNull PlaceholderFileCache.PathResolver pathResolver, @NotNull Duration forgetAfter) {
        super("file_exists", Category.FILES, Availability.EVERYWHERE, PATH);
        this.pathResolver = Objects.requireNonNull(pathResolver);
        this.results = RefreshingCache.<String, Boolean>builder("Persephone-FileExistsCondition", (path, previousResult) -> this.exists(path)).refreshAfter(REFRESH_INTERVAL).forgetUnusedAfter(forgetAfter).build();
    }

    @Override
    public boolean isMet(@NotNull ParameterValues values, @NotNull ConditionContext context) {
        String path = values.getString(PATH).strip();
        // It would lead to the game directory, which always exists
        if (path.isEmpty()) return false;
        Boolean known = FreshValuesScope.isActive() ? null : this.results.get(path);
        return (known != null) ? known : this.exists(path);
    }

    private boolean exists(@NotNull String path) {
        try {
            return Files.exists(this.pathResolver.resolve(path).path());
        } catch (IOException | RuntimeException ex) {
            // The path isn't valid or not allowed
            return false;
        }
    }

}
