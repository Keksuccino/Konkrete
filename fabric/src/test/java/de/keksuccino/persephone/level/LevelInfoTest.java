package de.keksuccino.persephone.level;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.storage.LevelSummary;
import net.minecraft.world.level.storage.LevelVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class LevelInfoTest {

    private static final Path ICON = Path.of("saves", "My World", "icon.png");

    @BeforeAll
    static void setUpMinecraft() {
        SharedConstants.tryDetectVersion();
    }

    /**
     * People read values out of this JSON with placeholders, so its names must never change.
     */
    @Test
    void jsonHasAllValuesWithTheirNames() {
        LevelSettings settings = new LevelSettings("My World!", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.HARD, false, false), true, WorldDataConfiguration.DEFAULT);
        JsonObject versionData = JsonParser.parseString("{\"version\":19133,\"LastPlayed\":1234,\"Version\":{\"Name\":\"26.4\",\"Id\":" + SharedConstants.getCurrentVersion().dataVersion().version() + ",\"Series\":\"main\",\"Snapshot\":false}}").getAsJsonObject();
        LevelVersion version = LevelVersion.parse(new Dynamic<>(JsonOps.INSTANCE, versionData));
        JsonObject json = JsonParser.parseString(new LevelInfo(new LevelSummary(settings, version, "My World", false, false, true, false, ICON)).toJson()).getAsJsonObject();

        assertEquals(List.of("file_name", "display_name", "requires_manual_conversion", "locked", "experimental", "icon_path", "game_type", "difficulty", "allow_commands", "settings_level_name", "last_played", "level_data_version", "minecraft_version_name", "snapshot", "can_edit", "can_recreate", "can_delete"), List.copyOf(json.keySet()));
        assertEquals("My World", json.get("file_name").getAsString());
        assertEquals("My World!", json.get("display_name").getAsString());
        assertEquals("My World!", json.get("settings_level_name").getAsString());
        assertEquals("creative", json.get("game_type").getAsString());
        assertEquals("hard", json.get("difficulty").getAsString());
        assertEquals(1234L, json.get("last_played").getAsLong());
        assertEquals("26.4", json.get("minecraft_version_name").getAsString());
        assertEquals(ICON.toAbsolutePath().toString(), json.get("icon_path").getAsString());
    }

    @Test
    void brokenWorldsOnlyMissTheUnknownValues() {
        LevelInfo corrupted = new LevelInfo(new LevelSummary.CorruptedLevelSummary("My World", ICON, 1234L));
        LevelInfo linked = new LevelInfo(new LevelSummary.SymlinkLevelSummary("My World", ICON));

        assertEquals("My World", corrupted.folderName);
        assertEquals("My World", corrupted.displayName);
        assertEquals(1234L, corrupted.lastPlayed);
        assertEquals("My World", linked.displayName);
        assertEquals(-1L, linked.lastPlayed);
        JsonObject json = JsonParser.parseString(corrupted.toJson()).getAsJsonObject();
        assertFalse(json.has("game_type"));
        assertFalse(json.has("difficulty"));
        assertFalse(json.has("minecraft_version_name"));
    }

}
