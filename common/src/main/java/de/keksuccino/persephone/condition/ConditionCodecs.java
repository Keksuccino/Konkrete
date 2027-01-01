package de.keksuccino.persephone.condition;

import com.google.gson.JsonPrimitive;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The format of saved conditions, see {@link ConditionGroup#CODEC}.
 *
 * <p><b>Fragile:</b> The names in here are in the files of users, so they can never change.</p>
 */
final class ConditionCodecs {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Gets written as text, but people who write files by hand can also use other things, see {@link #readValue}. */
    private static final Codec<String> VALUE = Codec.withAlternative(Codec.STRING, Codec.PASSTHROUGH.comapFlatMap(ConditionCodecs::readValue, text -> new Dynamic<>(JsonOps.INSTANCE, new JsonPrimitive(text))));
    private static final Codec<Map<String, String>> PARAMS = Codec.unboundedMap(Codec.STRING, VALUE);

    static final Codec<ConditionInstance> INSTANCE = new ReportingCodec<>(RecordCodecBuilder.<ConditionInstance>mapCodec(fields -> fields.group(
            Codec.STRING.fieldOf("condition").forGetter(ConditionInstance::getConditionIdentifier),
            PARAMS.optionalFieldOf("params", Map.of()).forGetter(instance -> instance.getValues().params),
            Codec.BOOL.optionalFieldOf("negated", false).forGetter(ConditionInstance::isNegated),
            Codec.STRING.optionalFieldOf("mod").forGetter(instance -> Optional.ofNullable(instance.getModId())),
            Codec.STRING.optionalFieldOf("id").forGetter(instance -> Optional.of(instance.getIdentifier()))
    ).apply(fields, (condition, params, negated, mod, id) -> new ConditionInstance(id.orElse(null), condition, mod.orElse(null), params, negated)))).codec();

    private static final Codec<ConditionGroup.Mode> MODE = Codec.STRING.comapFlatMap(ConditionCodecs::readMode, ConditionGroup.Mode::getIdentifier);

    /** Also reads a single condition and a list of conditions. */
    static final Codec<ConditionGroup> ROOT = createRootCodec();

    private ConditionCodecs() {
    }

    /**
     * Builds one codec for every level of groups instead of a recursive one, because that one would crash with a {@link StackOverflowError} if someone puts hundreds of groups into each other.
     */
    @NotNull
    private static Codec<ConditionGroup> createRootCodec() {
        Codec<ConditionNode> node = INSTANCE.flatComapMap(instance -> instance, ConditionCodecs::requireInstance);
        // The outermost group is one level too
        for (int depth = 1; depth < ConditionGroup.MAX_DEPTH; depth++) node = Codec.either(createGroupCodec(node), INSTANCE).xmap(Either::unwrap, ConditionCodecs::split);
        return Codec.withAlternative(createGroupCodec(node), Codec.withAlternative(node.listOf(), node, List::of), nodes -> ConditionGroup.of(ConditionGroup.Mode.ALL, nodes));
    }

    @NotNull
    private static Codec<ConditionGroup> createGroupCodec(@NotNull Codec<ConditionNode> node) {
        return new ReportingCodec<>(RecordCodecBuilder.<ConditionGroup>mapCodec(fields -> fields.group(
                MODE.optionalFieldOf("mode", ConditionGroup.Mode.ALL).forGetter(ConditionGroup::getMode),
                Codec.STRING.optionalFieldOf("name").forGetter(group -> Optional.ofNullable(group.getName())),
                node.listOf().fieldOf("conditions").forGetter(ConditionGroup::getNodes)
        ).apply(fields, (mode, name, nodes) -> ConditionGroup.of(mode, nodes).withName(name.orElse(null))))).codec();
    }

    @NotNull
    private static DataResult<ConditionInstance> requireInstance(@NotNull ConditionNode node) {
        return (node instanceof ConditionInstance instance) ? DataResult.success(instance) : DataResult.error(() -> "There can't be more than " + ConditionGroup.MAX_DEPTH + " groups inside of each other");
    }

    @NotNull
    private static Either<ConditionGroup, ConditionInstance> split(@NotNull ConditionNode node) {
        return switch (node) {
            case ConditionGroup group -> Either.left(group);
            case ConditionInstance instance -> Either.right(instance);
        };
    }

    @NotNull
    private static DataResult<ConditionGroup.Mode> readMode(@NotNull String identifier) {
        for (ConditionGroup.Mode mode : ConditionGroup.Mode.values()) {
            if (mode.getIdentifier().equals(identifier)) return DataResult.success(mode);
        }
        return DataResult.error(() -> "Unknown mode of a group: " + identifier);
    }

    @NotNull
    private static DataResult<String> readValue(@NotNull Dynamic<?> value) {
        // JSON keeps the number exactly like it's written, every other format only knows its value. NBT has no booleans, only numbers.
        if (value.getValue() instanceof JsonPrimitive primitive) return DataResult.success(primitive.getAsString());
        if (value.getValue() instanceof Boolean bool) return DataResult.success(bool.toString());
        return value.asNumber().map(String::valueOf);
    }

    /**
     * Logs fields that don't exist, which are mostly typos in files that people wrote by hand, like {@code negate} instead of {@code negated}. They are no error, so newer files still work in older versions.
     */
    private static final class ReportingCodec<T> extends MapCodec<T> {

        private final MapCodec<T> codec;

        private ReportingCodec(@NotNull MapCodec<T> codec) {
            this.codec = codec;
        }

        @Override
        public <O> DataResult<T> decode(DynamicOps<O> ops, MapLike<O> input) {
            DataResult<T> result = this.codec.decode(ops, input);
            // Everything that could be a group or an instance gets tried as both, so this must not report the fields of the other one
            if (result.isSuccess()) this.reportUnknownFields(ops, input);
            return result;
        }

        private <O> void reportUnknownFields(@NotNull DynamicOps<O> ops, @NotNull MapLike<O> input) {
            Set<O> knownFields = this.codec.keys(ops).collect(Collectors.toSet());
            List<O> unknownFields = input.entries().map(field -> field.getFirst()).filter(field -> !knownFields.contains(field)).toList();
            if (!unknownFields.isEmpty()) LOGGER.warn("[PERSEPHONE] Conditions have fields that don't exist, so they get ignored: {} in {}", unknownFields, input);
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

}
