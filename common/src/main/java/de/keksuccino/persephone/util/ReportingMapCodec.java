package de.keksuccino.persephone.util;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Works like another codec, but also logs fields that this one doesn't know. These are mostly typos in files that people wrote by hand, like {@code negate} instead of {@code negated}. They are no error, so newer files still work in older
 * versions.
 */
@ApiStatus.Internal
public final class ReportingMapCodec<T> extends MapCodec<T> {

    private static final Logger LOGGER = LogManager.getLogger();

    private final String description;
    private final MapCodec<T> codec;

    /**
     * @param description What the codec reads, as the start of a sentence, like {@code A condition}.
     */
    public ReportingMapCodec(@NotNull String description, @NotNull MapCodec<T> codec) {
        this.description = description;
        this.codec = codec;
    }

    @Override
    public <O> DataResult<T> decode(DynamicOps<O> ops, MapLike<O> input) {
        DataResult<T> result = this.codec.decode(ops, input);
        // Codecs with alternatives try all of them, so this must not report the fields of the other ones
        if (result.isSuccess()) this.reportUnknownFields(ops, input);
        return result;
    }

    private <O> void reportUnknownFields(@NotNull DynamicOps<O> ops, @NotNull MapLike<O> input) {
        Set<O> knownFields = this.codec.keys(ops).collect(Collectors.toSet());
        List<O> unknownFields = input.entries().map(field -> field.getFirst()).filter(field -> !knownFields.contains(field)).toList();
        if (!unknownFields.isEmpty()) LOGGER.warn("[PERSEPHONE] {} has fields that don't exist, so they get ignored: {} in {}", this.description, unknownFields, input);
    }

    @Override
    public <O> RecordBuilder<O> encode(T value, DynamicOps<O> ops, RecordBuilder<O> prefix) {
        return this.codec.encode(value, ops, prefix);
    }

    @Override
    public <O> Stream<O> keys(DynamicOps<O> ops) {
        return this.codec.keys(ops);
    }

    @Override
    public String toString() {
        return this.codec.toString();
    }

}
