package de.keksuccino.persephone.placeholder.placeholders.nbt;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.text.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks the server for NBT data. Gets sent as JSON, so renaming anything here breaks the connection to other versions. On the server, all of this comes from the client, so it can be anything.
 *
 * @param source {@code entity}, {@code block} or {@code storage}. The selector, position or storage ID that belongs to it is needed too, the others don't matter.
 * @param entitySelector A selector, player name or UUID, like in commands.
 * @param blockPosition Like in commands, also with {@code ~} and {@code ^}.
 * @param storageId The ID of a command storage.
 * @param path Like in {@code /data get}. NULL returns everything.
 * @param returnType {@code value}, {@code string}, {@code snbt} or {@code json}. NULL and unknown ones count as {@code value}.
 * @param scale Numbers get multiplied with it. NULL counts as 1.
 */
public record NbtQuery(@Nullable String source, @Nullable String entitySelector, @Nullable String blockPosition, @Nullable String storageId, @Nullable String path, @Nullable String returnType, @Nullable Double scale) {

    @NotNull
    static NbtQuery of(@NotNull DeserializedPlaceholderString dps) {
        return new NbtQuery(read(dps, "source_type"), read(dps, "entity_selector"), read(dps, "block_pos"), read(dps, "storage_id"), read(dps, "nbt_path"), read(dps, "return_type"), parseScale(dps));
    }

    @Nullable
    private static String read(@NotNull DeserializedPlaceholderString dps, @NotNull String name) {
        return StringUtils.stripToNull(dps.getValue(name));
    }

    /**
     * @return NULL if there is no valid scale.
     */
    @Nullable
    static Double parseScale(@NotNull DeserializedPlaceholderString dps) {
        return MathUtils.tryParseDouble(dps.getValue("scale"));
    }

}
