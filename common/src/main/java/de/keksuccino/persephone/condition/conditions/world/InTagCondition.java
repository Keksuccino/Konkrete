package de.keksuccino.persephone.condition.conditions.world;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.condition.conditions.BuiltInCondition;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * If a block or an item is in a tag. Works in every thread, because tags only get replaced as a whole.
 */
@ApiStatus.Internal
public final class InTagCondition extends BuiltInCondition {

    private static final String BLOCK = "block";
    private static final String ITEM = "item";
    private static final char TAG_PREFIX = '#';

    private static final Parameter TYPE = Parameter.builder("type", ParameterType.CHOICE).options(BLOCK, ITEM).defaultValue(BLOCK).build();
    private static final Parameter KEY = Parameter.builder("key", ParameterType.LOOKUP).lookup(ParameterLookups.BLOCKS).lookupWhen("type", ITEM, ParameterLookups.ITEMS).defaultValue("minecraft:oak_log").build();
    private static final Parameter TAG = Parameter.builder("tag", ParameterType.LOOKUP).lookup(ParameterLookups.BLOCK_TAGS).lookupWhen("type", ITEM, ParameterLookups.ITEM_TAGS).defaultValue("minecraft:logs").build();

    public InTagCondition() {
        super("is_in_tag", Category.WORLD, Availability.WORLD, TYPE, KEY, TAG);
    }

    @Override
    public boolean isMet(@NotNull ParameterValues values, @NotNull ConditionContext context) {
        // The client gets its tags from the server. Without a world, there are none at first, and the ones of the last world after that. Dedicated servers always have theirs.
        if (context.isClientSide() && (context.getLevel() == null)) return false;
        String type = values.getValidChoice(TYPE);
        if (type == null) return false;
        Registry<?> registry = type.equals(ITEM) ? BuiltInRegistries.ITEM : BuiltInRegistries.BLOCK;
        return isInTag(registry, values.getString(KEY), values.getString(TAG));
    }

    /**
     * @param tag Can have a {@code #} in front.
     * @return FALSE if the entry or the tag doesn't exist.
     */
    static <T> boolean isInTag(@NotNull Registry<T> registry, @NotNull String key, @NotNull String tag) {
        Identifier keyId = Identifier.tryParse(key.strip());
        String tagText = tag.strip();
        Identifier tagId = Identifier.tryParse((!tagText.isEmpty() && (tagText.charAt(0) == TAG_PREFIX)) ? tagText.substring(1) : tagText);
        if ((keyId == null) || (tagId == null)) return false;
        // Not getValue, because that one returns air for unknown IDs
        Holder.Reference<T> entry = registry.get(keyId).orElse(null);
        // Minecraft only compares the objects of tags and not their IDs, so this needs the one that TagKey.create always returns
        return (entry != null) && entry.is(TagKey.create(registry.key(), tagId));
    }

}
