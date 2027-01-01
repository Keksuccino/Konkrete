package de.keksuccino.persephone.hud.weave;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModDependenciesTest {

    @Test
    void dependenciesOfDependenciesCount() {
        ModDependencies dependencies = new ModDependencies();
        dependencies.add("minimap", "library");
        dependencies.add("library", "core");
        // Some mods depend on each other, which must not run forever
        dependencies.add("core", "library");
        assertTrue(dependencies.needs("minimap", "core"));
        assertFalse(dependencies.needs("core", "minimap"));
        assertFalse(dependencies.needs("minimap", "minimap"));
    }

}
