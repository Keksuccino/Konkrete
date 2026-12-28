package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.level.LevelInfo;
import de.keksuccino.persephone.level.LocalLevels;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import org.jetbrains.annotations.NotNull;

/**
 * Everything the world list knows about a world as JSON, see {@link LevelInfo}. If multiple worlds have the same name, it's the first one of the list.
 */
public final class LevelSaveDataPlaceholder extends BuiltInPlaceholder {

    private static final String LEVEL_NAME = "level_name";

    public LevelSaveDataPlaceholder() {
        super("level_save_data", PlaceholderCategory.WORLD, LEVEL_NAME, "World");
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String name = dps.getValue(LEVEL_NAME);
        if (name == null) return "";
        for (LevelInfo level : LocalLevels.getAll()) {
            if (level.levelName.equals(name)) return level.toJson();
        }
        return "";
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
