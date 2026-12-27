package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VersionUtilsTest {

    @Test
    void ordersVersions() {
        List<String> versions = List.of("0.9", "1.0-dev", "1.0-nightly.2", "1.0-snapshot-3", "1.0-snapshot-12", "1.0a1", "1.0.0-alpha.2", "1.0-beta", "1.0b2", "1.0.0-beta.10", "1.0-milestone", "1.0-pre1", "1.0-pre-release-2", "1.0-preview3", "1.0-rc", "1.0 RC 2", "1.0", "1.0.1-beta", "1.0.1", "1.9.9", "1.10", "3.11.3", "26.1", "26.2-rc-1", "26.2", "99999999999999999999.1");
        for (int older = 0; older < versions.size(); older++) {
            for (int newer = older + 1; newer < versions.size(); newer++) {
                String message = versions.get(older) + " < " + versions.get(newer);
                assertTrue(VersionUtils.compare(versions.get(older), versions.get(newer)) < 0, message);
                assertTrue(VersionUtils.isNewer(versions.get(newer), versions.get(older)), message);
                assertFalse(VersionUtils.isAtLeast(versions.get(older), versions.get(newer)), message);
            }
        }
    }

    @Test
    void handlesExtremelyLongVersions() {
        String version = "1.0-beta" + ".1".repeat(100_000);
        assertTrue(VersionUtils.isNewer("1" + ".1".repeat(100_000), version));
        assertTrue(VersionUtils.isNewer(version, "1.0-beta"));
    }

    @ParameterizedTest
    @CsvSource({"1.0,1.0.0", "v2.0.0,2", "3.11.3-26.4-fabric,3.11.3", "3.11.3+26.4-beta,3.11.3", "1.0-BETA2,1.0.0-beta.2", "01.2,1.02", "1.0-beta.2-26.4-fabric,1.0-beta.2", "FancyMenu 3.2,3.2", "1.0-alphabet,1.0", "'',''", "abc,xyz",
            "1.0-beta-26.4-fabric,1.0-beta", "1.2.0-b5f3c21,1.2.0", "1.2.0-3f5a9c1,1.2.0", "Beta 1.7.3,1.7.3-beta", "b1.7.3,1.7.3-beta", "mc1.20.1-0.5.8,0.5.8", "mc26.4-v2.0-beta.1,2.0-beta.1", "mc1.20.1,1.20.1"})
    void differentWritingsOfTheSameVersionAreEqual(String first, String second) {
        assertEquals(0, VersionUtils.compare(first, second));
        assertEquals(0, VersionUtils.compare(second, first));
        assertTrue(VersionUtils.isAtLeast(first, second));
        assertFalse(VersionUtils.isNewer(first, second));
    }

}
