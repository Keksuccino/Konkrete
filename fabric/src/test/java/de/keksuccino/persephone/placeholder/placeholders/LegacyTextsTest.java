package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static java.util.Map.entry;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Texts can have legacy identifiers, legacy parameter names and the legacy key {@code "values"} in them, and all of these have to do the same as the current ones.
 */
class LegacyTextsTest {

    /** The current identifiers of all placeholders that have legacy ones, by the legacy ones. */
    private static final Map<String, String> IDENTIFIERS = Map.ofEntries(
            entry("mcversion", "mc_version"), entry("loaderver", "loader_ver"), entry("loadername", "loader_name"), entry("modversion", "mod_version"), entry("loadedmods", "loaded_mods"), entry("totalmods", "total_mods"),
            entry("guiwidth", "gui_width"), entry("guiheight", "gui_height"), entry("guiscale", "gui_scale"), entry("mouseposx", "mouse_pos_x"), entry("mouseposy", "mouse_pos_y"),
            entry("playername", "player_name"), entry("playeruuid", "player_uuid"), entry("lastdeathmessage", "last_death_message"),
            entry("serverping", "server_ping"), entry("serverstatus", "server_status"), entry("serverversion", "server_version"), entry("serverplayercount", "server_player_count"), entry("servermotd", "server_motd"),
            entry("realtimeyear", "realtime_year"), entry("realtimemonth", "realtime_month"), entry("realtimeday", "realtime_day"), entry("realtimehour", "realtime_hour"), entry("realtimeminute", "realtime_minute"), entry("realtimesecond", "realtime_second"),
            entry("maxnum", "max_num"), entry("minnum", "min_num"), entry("absnum", "abs_num"), entry("negnum", "neg_num"),
            entry("percentram", "percent_ram"), entry("usedram", "used_ram"), entry("maxram", "max_ram"), entry("jvmcpu", "jvm_cpu"), entry("oscpu", "os_cpu"), entry("cpuinfo", "cpu_info"), entry("javaver", "java_ver"), entry("jvmname", "jvm_name"), entry("osname", "os_name"), entry("gpuinfo", "gpu_info"), entry("glver", "gl_ver"),
            entry("randomtext", "random_text"), entry("webtext", "web_text"),
            entry("player_item_use_progress_fm", "player_item_use_progress"), entry("player_position_delta_x_fm", "player_position_delta_x"), entry("player_position_delta_y_fm", "player_position_delta_y"), entry("player_position_delta_z_fm", "player_position_delta_z"),
            entry("camera_rotation_x_fm", "camera_rotation_x"), entry("camera_rotation_y_fm", "camera_rotation_y"), entry("camera_rotation_delta_x_fm", "camera_rotation_delta_x"), entry("camera_rotation_delta_y_fm", "camera_rotation_delta_y"),
            entry("slot_item_display_name_fm", "slot_item_display_name"), entry("action_bar_message_fm", "action_bar_message"), entry("action_bar_message_time_fm", "action_bar_message_time"), entry("highlighted_item_time_fm", "highlighted_item_time"),
            entry("drippy_fps", "fps"), entry("drippy_gpu_info", "gpu_info"), entry("drippy_opengl_version", "gl_ver"), entry("drippy_cpu_info", "cpu_info"), entry("drippy_java_version", "java_ver"), entry("drippy_java_vm", "jvm_name"), entry("drippy_operating_system", "os_name"));

    @BeforeAll
    static void registerPlaceholders() {
        BuiltInPlaceholders.register();
    }

    @Test
    void legacyIdentifiersLeadToTheSamePlaceholder() {
        IDENTIFIERS.forEach((legacyIdentifier, identifier) -> {
            Placeholder placeholder = PlaceholderRegistry.getPlaceholder(identifier);
            assertNotNull(placeholder, identifier);
            assertEquals(identifier, placeholder.getIdentifier());
            assertSame(placeholder, PlaceholderRegistry.getPlaceholder(legacyIdentifier), legacyIdentifier);
        });
    }

    @Test
    void theListOfLegacyIdentifiersIsComplete() {
        Set<String> identifiers = new HashSet<>();
        for (Placeholder placeholder : BuiltInPlaceholders.getAll()) identifiers.addAll(placeholder.getLegacyIdentifiers());
        assertEquals(IDENTIFIERS.keySet(), identifiers);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{\"placeholder\":\"maxnum\",\"values\":{\"first\":\"10\",\"second\":\"15\"}} | 15",
            "{\"placeholder\":\"maxnum\",\"values\":{\"first\":\"{\"placeholder\":\"absnum\",\"values\":{\"num\":\"-20\"}}\",\"second\":\"15\"}} | 20",
            "{\"placeholder\":\"randomtext\",\"values\":{\"path\":\"just text\",\"interval\":\"10\"}} | just text",
            "{\"placeholder\":\"randomtext\",\"values\":{\"path\":\"just text\",\"source\":\"source wins\"}} | source wins",
            "{\"placeholder\":\"base64_decode\",\"values\":{\"value\":\"dGV4dA==\"}} | text",
            "{\"placeholder\":\"base64_decode\",\"values\":{\"text\":\"dGV4dA==\",\"value\":\"w6QgYg==\"}} | text",
            "{\"placeholder\":\"base64_encode\",\"values\":{\"value\":\"text\"}} | dGV4dA==",
            "{\"placeholder\":\"base64_encode\",\"values\":{\"value\":\"wrong\",\"text\":\"text\"}} | dGV4dA=="
    })
    void legacyTextsHaveTheSameResult(String text, String expected) {
        assertEquals(expected, PlaceholderParser.replacePlaceholders(text));
    }

}
