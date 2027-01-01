package de.keksuccino.persephone.util;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.keksuccino.persephone.json.JsonCodecs;
import de.keksuccino.persephone.media.image.LogCapture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ReportingMapCodecTest {

    private static final Codec<Point> POINT = new ReportingMapCodec<>("A point", RecordCodecBuilder.<Point>mapCodec(fields -> fields.group(Codec.INT.fieldOf("x").forGetter(Point::x), Codec.INT.optionalFieldOf("y", 0).forGetter(Point::y)).apply(fields, Point::new))).codec();

    @Test
    void knownFieldsAreFine() {
        try (LogCapture problems = LogCapture.problemsOf(ReportingMapCodec.class)) {
            assertEquals(new Point(1, 2), JsonCodecs.read(POINT, JsonCodecs.write(POINT, new Point(1, 2)), "point"));
            assertEquals(new Point(1, 0), JsonCodecs.read(POINT, "{\"x\":1}", "point"));
            assertEquals(0, problems.messages().size());
        }
    }

    @Test
    void unknownFieldsGetReportedInEveryFormat() {
        CompoundTag nbt = new CompoundTag();
        nbt.putInt("x", 1);
        nbt.putInt("z", 3);
        try (LogCapture problems = LogCapture.problemsOf(ReportingMapCodec.class)) {
            assertEquals(new Point(1, 0), JsonCodecs.read(POINT, "{\"x\":1,\"z\":3}", "point"));
            assertEquals(1, problems.messages().size());
            assertEquals(new Point(1, 0), POINT.parse(NbtOps.INSTANCE, nbt).getOrThrow());
            assertEquals(2, problems.messages().size());
        }
    }

    /** Something that isn't a point at all can still be right for another codec. */
    @Test
    void objectsThatCantGetReadAreNotReported() {
        try (LogCapture problems = LogCapture.problemsOf(ReportingMapCodec.class)) {
            assertEquals("fallback", JsonCodecs.read(Codec.withAlternative(POINT.xmap(Point::toString, text -> new Point(0, 0)), Codec.unboundedMap(Codec.STRING, Codec.INT), map -> "fallback"), "{\"z\":3}", "point"));
            assertEquals(0, problems.messages().size());
        }
    }

    private record Point(int x, int y) {
    }

}
