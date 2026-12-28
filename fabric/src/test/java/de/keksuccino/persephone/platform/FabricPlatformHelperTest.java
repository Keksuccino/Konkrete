package de.keksuccino.persephone.platform;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FabricPlatformHelperTest {

    @Test
    void loaderVersionIsNotTheOneOfFabricApi() {
        List<String> requestedModIds = new ArrayList<>();
        FabricPlatformHelper helper = new FabricPlatformHelper() {
            @Override
            public String getModVersion(String modId) {
                requestedModIds.add(modId);
                return "0.20.1";
            }
        };
        assertEquals("0.20.1", helper.getLoaderVersion());
        assertEquals(List.of("fabricloader"), requestedModIds);
    }

    @Test
    void minimumVersionNeedsTheModToBeLoaded() {
        FabricPlatformHelper helper = new FabricPlatformHelper() {
            @Override
            public boolean isModLoaded(String modId) {
                return modId.equals("loaded");
            }
            @Override
            public String getModVersion(String modId) {
                return this.isModLoaded(modId) ? "2.1.0-26.4-fabric" : super.getModVersion(modId);
            }
        };
        assertTrue(helper.isModVersionAtLeast("loaded", "2.1"));
        assertFalse(helper.isModVersionAtLeast("loaded", "2.1.1"));
        // Mods that aren't loaded have the version 0.0.0
        assertFalse(helper.isModVersionAtLeast("missing", "0.0.0"));
    }

}
