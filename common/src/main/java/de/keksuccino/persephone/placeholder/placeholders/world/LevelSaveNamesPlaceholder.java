package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.level.LevelInfo;
import de.keksuccino.persephone.level.LocalLevels;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.StringJoiner;

/**
 * The names of all worlds in the saves folder.
 */
public final class LevelSaveNamesPlaceholder extends BuiltInPlaceholder {

    private static final String SEPARATOR = "separator";
    private static final String DEFAULT_SEPARATOR = ", ";

    public LevelSaveNamesPlaceholder() {
        super("level_save_names", PlaceholderCategory.WORLD, SEPARATOR, DEFAULT_SEPARATOR);
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        return joinNames(LocalLevels.getAll(), dps.getString(SEPARATOR, DEFAULT_SEPARATOR));
    }

    @NotNull
    static String joinNames(@NotNull List<LevelInfo> levels, @NotNull String separator) {
        StringJoiner names = new StringJoiner(separator);
        for (LevelInfo level : levels) names.add(level.levelName);
        return names.toString();
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
