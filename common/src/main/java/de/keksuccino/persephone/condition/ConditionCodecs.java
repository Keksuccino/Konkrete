package de.keksuccino.persephone.condition;

import com.google.gson.JsonPrimitive;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.keksuccino.persephone.util.CodecUtils;
import de.keksuccino.persephone.util.ReportingMapCodec;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The format of saved conditions, see {@link ConditionGroup#CODEC}.
 *
 * <p><b>Fragile:</b> The names in here are in the files of users, so they can never change.</p>
 */
final class ConditionCodecs {

    /** Gets written as text, but people who write files by hand can also use other things, see {@link #readValue}. */
    private static final Codec<String> VALUE = Codec.withAlternative(Codec.STRING, Codec.PASSTHROUGH.comapFlatMap(ConditionCodecs::readValue, text -> new Dynamic<>(JsonOps.INSTANCE, new JsonPrimitive(text))));
    private static final Codec<Map<String, String>> PARAMS = Codec.unboundedMap(Codec.STRING, VALUE);

    /** For the codec of groups. Only the finished codecs drop partial results, because the message of an error is a lot shorter and clearer as long as there is one. */
    private static final Codec<ConditionInstance> INNER_INSTANCE = new ReportingMapCodec<>("A condition", RecordCodecBuilder.<ConditionInstance>mapCodec(fields -> fields.group(
            Codec.STRING.fieldOf("condition").forGetter(ConditionInstance::getConditionIdentifier),
            PARAMS.optionalFieldOf("params", Map.of()).forGetter(instance -> instance.getValues().params),
            Codec.BOOL.optionalFieldOf("negated", false).forGetter(ConditionInstance::isNegated),
            Codec.STRING.optionalFieldOf("mod").forGetter(instance -> Optional.ofNullable(instance.getModId())),
            Codec.STRING.optionalFieldOf("id").forGetter(instance -> Optional.of(instance.getIdentifier()))
    ).apply(fields, (condition, params, negated, mod, id) -> new ConditionInstance(id.orElse(null), condition, mod.orElse(null), params, negated)))).codec();

    static final Codec<ConditionInstance> INSTANCE = CodecUtils.withoutPartialResults(INNER_INSTANCE);

    private static final Codec<ConditionGroup.Mode> MODE = Codec.STRING.comapFlatMap(ConditionCodecs::readMode, ConditionGroup.Mode::getIdentifier);

    /** Also reads a single condition and a list of conditions. */
    static final Codec<ConditionGroup> ROOT = CodecUtils.withoutPartialResults(createRootCodec());

    private ConditionCodecs() {
    }

    /**
     * Builds one codec for every level of groups instead of a recursive one, because that one would crash with a {@link StackOverflowError} if someone puts hundreds of groups into each other.
     */
    @NotNull
    private static Codec<ConditionGroup> createRootCodec() {
        Codec<ConditionNode> node = INNER_INSTANCE.flatComapMap(instance -> instance, ConditionCodecs::requireInstance);
        // The outermost group is one level too
        for (int depth = 1; depth < ConditionGroup.MAX_DEPTH; depth++) node = Codec.either(createGroupCodec(node), INNER_INSTANCE).xmap(Either::unwrap, ConditionCodecs::split);
        return Codec.withAlternative(createGroupCodec(node), Codec.withAlternative(node.listOf(), node, List::of), nodes -> ConditionGroup.of(ConditionGroup.Mode.ALL, nodes));
    }

    @NotNull
    private static Codec<ConditionGroup> createGroupCodec(@NotNull Codec<ConditionNode> node) {
        return new ReportingMapCodec<>("A group of conditions", RecordCodecBuilder.<ConditionGroup>mapCodec(fields -> fields.group(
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

}
