package de.keksuccino.persephone.level.raid;

import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RaidSnapshotTest {

    @Test
    void remainingWavesNeverGetNegative() {
        assertEquals(5, new RaidSnapshot(5, 0, List.of()).remainingWaves());
        assertEquals(2, new RaidSnapshot(5, 3, List.of()).remainingWaves());
        assertEquals(0, new RaidSnapshot(3, 4, List.of()).remainingWaves());
        assertEquals(0, new RaidSnapshot(-1, -3, List.of()).totalWaves());
    }

}
