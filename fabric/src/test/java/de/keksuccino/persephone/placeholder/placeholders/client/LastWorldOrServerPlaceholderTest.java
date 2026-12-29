package de.keksuccino.persephone.placeholder.placeholders.client;

import de.keksuccino.persephone.level.LastLevel;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LastWorldOrServerPlaceholderTest {

    private static final LastLevel WORLD = new LastLevel(false, "/games/.minecraft/saves/Season 1.5");
    private static final LastLevel SERVER = new LastLevel(true, "play.example.net");

    private final AtomicReference<LastLevel> lastLevel = new AtomicReference<>();
    private final LastWorldOrServerPlaceholder placeholder = new LastWorldOrServerPlaceholder(this.lastLevel::get);

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "both, true, /games/.minecraft/saves/Season 1.5",
            "both, null, /games/.minecraft/saves/Season 1.5",
            "world, true, /games/.minecraft/saves/Season 1.5",
            "both, false, Season 1.5",
            "world, ' FALSE ', Season 1.5",
            "' World', false, Season 1.5",
            "server, false, ''",
            "worlds, true, ''",
            "null, true, ''"
    })
    void worldsHaveAPathAndAName(String type, String fullPath, String expected) {
        this.lastLevel.set(WORLD);

        assertEquals(expected, this.replace(type, fullPath));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"both, true, play.example.net:25565", "both, false, play.example.net:25565", "server, null, play.example.net:25565", "world, true, ''", "null, true, ''"})
    void serversAlwaysHaveAPort(String type, String fullPath, String expected) {
        this.lastLevel.set(SERVER);

        assertEquals(expected, this.replace(type, fullPath));
    }

    @Test
    void enteredPortsStay() {
        this.lastLevel.set(new LastLevel(true, "play.example.net:12345"));
        assertEquals("play.example.net:12345", this.replace("both", "true"));
        this.lastLevel.set(new LastLevel(true, "127.0.0.1:25565"));
        assertEquals("127.0.0.1:25565", this.replace("server", "true"));
    }

    @Test
    void nothingGetsReturnedBeforeTheFirstLevel() {
        assertEquals("", this.replace("both", "true"));
        assertEquals("{type=both, full_world_path=true}", this.placeholder.getDefaultPlaceholderString().params.toString());
    }

    private String replace(@Nullable String type, @Nullable String fullPath) {
        Map<String, String> values = new HashMap<>();
        if (type != null) values.put("type", type);
        if (fullPath != null) values.put("full_world_path", fullPath);
        return this.placeholder.getReplacementFor(DeserializedPlaceholderString.build("last_world_server", values));
    }

}
