package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.item.ItemStackUtils;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.testing.TestInstances;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the setups of users get from the events.
 */
class ItemEventsTest {

    @BeforeAll
    static void registerEvents() {
        BuiltInEvents.register();
    }

    /**
     * Also checks that every value fits to the description of its variable.
     */
    private static <T> Map<String, String> readVariables(EventType<T> event, T data) {
        Map<String, String> values = new HashMap<>();
        EventType.Listener listener = EventTrigger.of(event).listen(context -> {
            for (Parameter variable : event.getVariables()) values.put(variable.getName(), context.getVariables().get(variable.getName()));
        });
        event.fire(data);
        listener.remove();
        for (Parameter variable : event.getVariables()) assertTrue(variable.isValid(values.get(variable.getName())), () -> variable.getName() + " = " + values.get(variable.getName()));
        return values;
    }

    private static Map<String, String> readUse(ItemEvents.ItemUse use) {
        Map<String, String> values = readVariables(ItemEvents.USED, use);
        assertEquals("minecraft:stick", values.remove("item_key"));
        return values;
    }

    private static ItemStack stick() {
        return ItemStackUtils.createDisplayStack(Items.STICK);
    }

    @Test
    void stacksHaveAKeyAndACount() {
        ItemStack item = ItemStackUtils.createDisplayStack(Items.STONE, 12);
        Map<String, String> expected = Map.of("item_key", "minecraft:stone", "item_count", "12");
        assertEquals(expected, readVariables(ItemEvents.PICKED_UP, item));
        assertEquals(expected, readVariables(ItemEvents.DROPPED, item));
        assertEquals(Map.of("item_key", "minecraft:stone"), readVariables(ItemEvents.CONSUMED, item));
    }

    @Test
    void useOnBlock() {
        ItemEvents.ItemUse use = ItemEvents.ItemUse.onBlock(stick(), InteractionHand.MAIN_HAND, new BlockPos(-5, 64, 7), Blocks.DIRT.defaultBlockState());
        assertEquals(Map.of("used_on_type", "block", "used_on_entity_key", "", "used_on_block_key", "minecraft:dirt", "target_pos_x", "-5", "target_pos_y", "64", "target_pos_z", "7"), readUse(use));
    }

    @Test
    void useOnEntity() {
        ItemEvents.ItemUse use = ItemEvents.ItemUse.onEntity(stick(), InteractionHand.MAIN_HAND, TestInstances.allocate(TestHorse.class), new Vec3(1.5D, 64.0D, -2.25D));
        assertEquals(Map.of("used_on_type", "entity", "used_on_entity_key", "minecraft:horse", "used_on_block_key", "", "target_pos_x", "1.5", "target_pos_y", "64", "target_pos_z", "-2.25"), readUse(use));
    }

    @Test
    void useWithoutTarget() {
        ItemEvents.ItemUse use = ItemEvents.ItemUse.withoutTarget(stick(), InteractionHand.OFF_HAND);
        assertEquals(Map.of("used_on_type", "none", "used_on_entity_key", "", "used_on_block_key", "", "target_pos_x", "", "target_pos_y", "", "target_pos_z", ""), readUse(use));
    }

    @ParameterizedTest
    @CsvSource({"MAINHAND, tool", "OFFHAND, tool", "HEAD, armor", "FEET, armor", "SADDLE, other"})
    void brokenItemsHaveATypeThatDependsOnTheirSlot(EquipmentSlot slot, String type) {
        assertEquals(Map.of("item_key", "minecraft:stick", "item_type", type), readVariables(ItemEvents.BROKEN, new ItemEvents.ItemBreak(stick(), slot)));
    }

    @Test
    void hoveredItemsHaveTheirNameWithAndWithoutFormatting() {
        Component name = Component.literal("§cMagic ").append(Component.translatable("item.minecraft.stick"));
        ItemStack item = ItemStackUtils.createDisplayStack(Items.STICK, 3);
        item.set(DataComponents.CUSTOM_NAME, name);
        Map<String, String> values = readVariables(ItemEvents.HOVERED, new ItemEvents.ItemHover(item, TestInstances.allocate(Slot.class), null));
        assertEquals("minecraft:stick", values.get("item_key"));
        assertEquals("3", values.get("item_count"));
        assertEquals(ComponentConverter.toPlainText(name), values.get("item_display_name_string"));
        assertTrue(values.get("item_display_name_string").startsWith("Magic "), values.get("item_display_name_string"));
        assertEquals(item.getHoverName(), ComponentConverter.fromJson(values.get("item_display_name_json")));
    }

    private static final class TestHorse extends Horse {

        private TestHorse() {
            super(null, null);
        }

        @Override
        public EntityType<?> getType() {
            return EntityTypes.HORSE;
        }

    }

}
