package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.item.ItemStackUtils;
import de.keksuccino.persephone.level.raid.RaidSnapshot;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import net.minecraft.SharedConstants;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Texts of users depend on the identifiers, values and results, so none of this may ever change.
 */
class WorldPlaceholdersTest {

    @BeforeAll
    static void registerPlaceholders() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        WorldPlaceholders.registerAll();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", emptyValue = "", value = {
            "current_player_health | 0.0 | {}",
            "max_player_health | 0.0 | {}",
            "current_player_health_percent | 0 | {}",
            "current_player_absorption_health | 0.0 | {}",
            "max_player_absorption_health | 0.0 | {}",
            "current_player_absorption_health_percent | 0 | {}",
            "current_player_hunger | 0.0 | {}",
            "max_player_hunger | 0.0 | {}",
            "current_player_hunger_percent | 0 | {}",
            "current_player_hunger_saturation | 0.0 | {}",
            "current_player_armor | 0.0 | {}",
            "max_player_armor | 0.0 | {}",
            "current_player_armor_percent | 0 | {}",
            "player_armor_toughness | 0.0 | {}",
            "current_player_oxygen | 0.0 | {}",
            "max_player_oxygen | 0.0 | {}",
            "current_player_oxygen_percent | 0 | {}",
            "current_player_exp | 0.0 | {}",
            "current_player_exp_progress | 0 | {}",
            "current_player_level | 0 | {}",
            "player_attack_strength | 0 | {}",
            "player_item_use_progress_fm | 0.0 | {}",
            "effects_count | 0 | {}",
            "active_effect | '' | {effect_index=0}",
            "player_gamemode | '' | {}",
            "current_mount_health | 0.0 | {}",
            "max_mount_health | 0.0 | {}",
            "current_mount_health_percent | 0 | {}",
            "current_mount_jump_meter | 0 | {}",
            "player_x_coordinate | 0 | {}",
            "player_y_coordinate | 0 | {}",
            "player_z_coordinate | 0 | {}",
            "player_view_direction | '' | {}",
            "active_hotbar_slot | 0 | {}",
            "slot_item | '' | {slot=0}",
            "slot_item_count | 0 | {slot=0}",
            "slot_item_durability | 0 | {slot=0, format=current}",
            "slot_item_display_name_fm | '' | {slot=slot_number, ignore_spectator=false}",
            "inventory_slot_food_point_restore_amount | 0.0 | {slot=0}",
            "inventory_item_count | 0 | {item=minecraft:stone}",
            "hovered_inventory_item | '' | {}",
            "item_category | '' | {item=minecraft:stone, as_key=false}",
            "boss_count | 0 | {}",
            "boss_name | '' | {boss_index=0, as_json=false}",
            "current_boss_health | 0 | {boss_index=0}",
            "current_title | '' | {is_subtitle=false, as_json=false}",
            "game_time | 0 | {}",
            "world_daytime | 0 | {}",
            "world_daytime_hour | 06 | {twelve_hour_format=false}",
            "world_daytime_minute | 00 | {}",
            "world_difficulty | '' | {}",
            "current_dimension | '' | {as_key=true}",
            "current_biome | '' | {as_key=true}",
            "current_world_seed | '' | {}",
            "current_server_ip | '' | {}",
            "world_players_list | '' | {separator=, }",
            "gamerule_value | '' | {name=advance_time}"
    })
    void placeholdersThatNeedAWorld(String id, String textOutsideOfWorlds, String exampleValues) {
        WorldPlaceholder placeholder = assertInstanceOf(WorldPlaceholder.class, PlaceholderRegistry.getPlaceholder(id));

        assertEquals(textOutsideOfWorlds, placeholder.fallback);
        assertValues(placeholder, exampleValues);
        assertFalse(placeholder.canRunAsync());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "action_bar_message_fm | false | {}",
            "action_bar_message_time_fm | false | {}",
            "highlighted_item_time_fm | false | {}",
            "camera_rotation_x_fm | false | {}",
            "camera_rotation_y_fm | false | {}",
            "camera_rotation_delta_x_fm | false | {}",
            "camera_rotation_delta_y_fm | false | {}",
            "player_position_delta_x_fm | false | {}",
            "player_position_delta_y_fm | false | {}",
            "player_position_delta_z_fm | false | {}",
            "active_raid_total_waves | true | {}",
            "active_raid_current_wave | true | {}",
            "active_raid_remaining_waves | true | {}",
            "active_raid_alive_raiders_count | true | {}",
            "active_raid_alive_raiders_list | true | {}",
            "level_save_count | true | {}",
            "level_save_names | true | {separator=, }",
            "level_save_data | true | {level_name=World}"
    })
    void placeholdersThatAlsoWorkOutsideOfWorlds(String id, boolean threadSafe, String exampleValues) {
        Placeholder placeholder = PlaceholderRegistry.getPlaceholder(id);

        assertNotNull(placeholder);
        assertValues(placeholder, exampleValues);
        assertEquals(threadSafe, placeholder.canRunAsync());
    }

    private static void assertValues(Placeholder placeholder, String exampleValues) {
        assertEquals(exampleValues, placeholder.getDefaultPlaceholderString().values.toString());
        assertEquals(List.copyOf(placeholder.getDefaultPlaceholderString().values.keySet()), PlaceholderRegistry.getValueNames(placeholder));
        // Client classes must never get loaded on dedicated servers
        assertTrue(placeholder.isClientOnly());
    }

    /**
     * The game lets players hold a bow for an hour, but it's fully drawn after a second.
     */
    @ParameterizedTest
    @CsvSource({"bow, 0, 0.0", "bow, 10, 0.41666666", "bow, 20, 1.0", "bow, 1200, 1.0", "apple, 8, 0.25", "apple, 32, 1.0", "crossbow, 7200, 0.1"})
    void itemUseProgressShowsHowFarABowIsDrawn(String item, int ticks, String progress) throws ReflectiveOperationException {
        WorldPlaceholder placeholder = assertInstanceOf(WorldPlaceholder.class, PlaceholderRegistry.getPlaceholder("player_item_use_progress_fm"));
        ItemUser player = ItemUser.create(ItemStackUtils.createDisplayStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(item))), ticks);

        assertEquals(progress, placeholder.read(placeholder.getDefaultPlaceholderString(), player, null));
    }

    @Test
    void raidersGetJoinedWithTheirTypeAndId() {
        UUID pillager = UUID.fromString("0d9a4b2e-5f1c-4a8e-9b3d-6c2f1e7a8b90");
        UUID ravager = UUID.fromString("7b1c2d3e-4f50-4617-8a9b-0c1d2e3f4a5b");
        RaidSnapshot raid = new RaidSnapshot(8, 3, List.of(new RaidSnapshot.Raider(Identifier.parse("pillager"), pillager), new RaidSnapshot.Raider(Identifier.parse("ravager"), ravager)));

        assertEquals("minecraft:pillager#" + pillager + ",minecraft:ravager#" + ravager, WorldPlaceholders.joinRaiders(raid));
        assertEquals("", WorldPlaceholders.joinRaiders(new RaidSnapshot(8, 3, List.of())));
    }

    @ParameterizedTest
    @CsvSource({"10, 20, 50", "20, 20, 100", "0.1, 20, 0", "30, 20, 150", "13, 20, 65", "0, 20, 0", "5, 0, 0", "0, 0, 0"})
    void percentagesAreWholeNumbers(float value, float max, int percentage) {
        assertEquals(percentage, WorldValuePlaceholder.toPercentage(value, max));
    }

    /**
     * A player that uses an item, but has no world. That's only possible without running the constructor.
     */
    private static final class ItemUser extends LocalPlayer {

        private ItemUser() {
            super(null, null, null, null, null, null, false, null, null);
        }

        private static ItemUser create(ItemStack item, int ticks) throws ReflectiveOperationException {
            Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
            unsafe.setAccessible(true);
            ItemUser player = (ItemUser) ((Unsafe) unsafe.get(null)).allocateInstance(ItemUser.class);
            player.useItem = item;
            player.useItemRemaining = item.getUseDuration(player) - ticks;
            return player;
        }

        @Override
        public boolean isUsingItem() {
            return true;
        }

    }

}
