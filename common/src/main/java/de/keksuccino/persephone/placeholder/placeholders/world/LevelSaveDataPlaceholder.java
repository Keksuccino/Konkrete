package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.level.LevelInfo;
import de.keksuccino.persephone.level.LocalLevels;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;

/**
 * Everything the world list knows about a world as JSON, see {@link LevelInfo}. If multiple worlds have the same name, it's the first one of the list.
 */
public final class LevelSaveDataPlaceholder extends BuiltInPlaceholder {

    private static final Parameter LEVEL_NAME = Parameter.builder("level_name", ParameterType.LOOKUP).lookup(ParameterLookups.WORLDS).example("New World").build();

    public LevelSaveDataPlaceholder() {
        super("level_save_data", Category.WORLD, PlaceholderAvailability.EVERYWHERE, LEVEL_NAME);
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String name = dps.getValue(LEVEL_NAME);
        if (name == null) return "";
        for (LevelInfo level : LocalLevels.getAll()) {
            if (level.displayName.equals(name)) return level.toJson();
        }
        return "";
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
