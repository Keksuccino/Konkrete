package de.keksuccino.persephone.parameter.lookup;

import de.keksuccino.persephone.parameter.ParameterLookup;
import org.junit.jupiter.api.Test;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CommonLookupsTest {

    @Test
    void offersAllTimeZonesAfterTheOneOfTheSystem() {
        List<String> values = CommonLookups.getTimeZones().stream().map(ParameterLookup.Entry::value).toList();
        assertEquals("system", values.getFirst());
        List<String> zones = values.subList(1, values.size());
        assertEquals(ZoneId.getAvailableZoneIds().stream().sorted().toList(), zones);
        for (String zone : zones) assertDoesNotThrow(() -> ZoneId.of(zone), zone);
    }

}
