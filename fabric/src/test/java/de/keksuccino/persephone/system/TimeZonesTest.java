package de.keksuccino.persephone.system;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

class TimeZonesTest {

    @ParameterizedTest
    @CsvSource({"Europe/Berlin, Europe/Berlin", "europe/berlin, Europe/Berlin", "' AMERICA/new_york ', America/New_York", "UTC+2, UTC+02:00", "utc+2, UTC+02:00", "+05:30, +05:30", "z, Z"})
    void namesWorkInUpperAndLowerCase(String name, String id) {
        assertTrue(TimeZones.exists(name));
        assertEquals(id, TimeZones.get(name).getId());
        // Comes from the cache now
        assertEquals(ZoneId.of(id), TimeZones.find(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "system", "SYSTEM"})
    void theOneOfTheComputerHasItsOwnName(String name) {
        assertEquals(ZoneId.systemDefault(), TimeZones.find(name));
    }

    @Test
    void unknownNamesCanBeToldApart() {
        for (String name : new String[]{"nonsense", "Europe", "Europe/Nowhere", "UTC+99"}) {
            assertNull(TimeZones.find(name), name);
            assertFalse(TimeZones.exists(name), name);
            assertEquals(ZoneId.systemDefault(), TimeZones.get(name), name);
        }
    }

}
