package de.keksuccino.persephone.util;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import org.jetbrains.annotations.NotNull;

/**
 * Helpers for building {@link Codec}s.
 */
public final class CodecUtils {

    private CodecUtils() {
    }

    /**
     * Makes a codec that reads everything or nothing. Other codecs also return the part they could read if something in the data is wrong, and a lot of code uses it, for example everything in Minecraft that reads NBT with
     * {@code resultOrPartial}. That's good for a list of items, but not for things that do something else with only a part of their data, like conditions. Lists of such things still keep all entries that are fine.
     */
    @NotNull
    public static <A> Codec<A> withoutPartialResults(@NotNull Codec<A> codec) {
        return codec.mapResult(new Codec.ResultFunction<>() {

            @Override
            public <T> DataResult<Pair<A, T>> apply(DynamicOps<T> ops, T input, DataResult<Pair<A, T>> result) {
                return result.error().<DataResult<Pair<A, T>>>map(error -> DataResult.error(error.messageSupplier(), error.lifecycle())).orElse(result);
            }

            @Override
            public <T> DataResult<T> coApply(DynamicOps<T> ops, A input, DataResult<T> result) {
                return result;
            }

            @Override
            public String toString() {
                return "WithoutPartialResults";
            }

        });
    }

}
