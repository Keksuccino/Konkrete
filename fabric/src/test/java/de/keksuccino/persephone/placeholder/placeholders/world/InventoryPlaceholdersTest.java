package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.item.ItemStackUtils;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryPlaceholdersTest {

    @BeforeAll
    static void setUpMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void emptySlotsAreAirButHaveNoOtherValues() {
        assertEquals("minecraft:air", InventorySlotPlaceholder.getItemKey(ItemStack.EMPTY));
        assertNull(InventorySlotPlaceholder.getCount(ItemStack.EMPTY));
        assertNull(InventorySlotPlaceholder.getFoodPoints(ItemStack.EMPTY));
    }

    @Test
    void itemsHaveAKeyCountAndFoodPoints() {
        ItemStack apples = ItemStackUtils.createDisplayStack(Items.APPLE, 12);

        assertEquals("minecraft:apple", InventorySlotPlaceholder.getItemKey(apples));
        assertEquals("12", InventorySlotPlaceholder.getCount(apples));
        assertEquals("4.0", InventorySlotPlaceholder.getFoodPoints(apples));
        assertNull(InventorySlotPlaceholder.getFoodPoints(ItemStackUtils.createDisplayStack(Items.STONE)));
    }

    @ParameterizedTest
    @CsvSource({"current, 150", "remaining, 150", "CURRENT, 150", "unknown, 150", "'', 150", "max, 250", "damage, 100", "percentage, 60", "Percent, 60"})
    void durabilityHasMultipleFormats(String format, String expected) {
        Parameter parameter = PlaceholderRegistry.getParameters(new SlotItemDurabilityPlaceholder()).get("format");
        String option = new ParameterValues(Map.of("format", format)).getChoice(parameter);

        assertEquals(expected, SlotItemDurabilityPlaceholder.format(option, 100, 250));
    }

    @Test
    void brokenItemsNeverHaveANegativeDurability() {
        assertEquals("0", SlotItemDurabilityPlaceholder.format("current", 300, 250));
        assertEquals("0", SlotItemDurabilityPlaceholder.format("percentage", 0, 0));
    }

    @Test
    void displayNamesKeepTheTranslationAndHaveTheColorOfTheRarity() {
        ItemStack star = ItemStackUtils.createDisplayStack(Items.NETHER_STAR);
        star.set(DataComponents.RARITY, Rarity.EPIC);
        String name = SlotItemDisplayNamePlaceholder.getDisplayName(star, null);

        assertTrue(name.contains(Items.NETHER_STAR.getDescriptionId()), name);
        assertEquals(TextColor.fromLegacyFormat(Rarity.EPIC.color()), ComponentConverter.fromJson(name).getStyle().getColor());
    }

    @Test
    void itemsGetCountedInTheWholeInventory() {
        // Counting never uses the player of the inventory, so it doesn't need one
        Inventory inventory = new Inventory(null, new EntityEquipment());
        inventory.setItem(0, ItemStackUtils.createDisplayStack(Items.STONE, 64));
        inventory.setItem(20, ItemStackUtils.createDisplayStack(Items.STONE, 3));
        inventory.setItem(35, ItemStackUtils.createDisplayStack(Items.APPLE, 5));

        assertEquals(67, InventoryItemCountPlaceholder.count(inventory, Items.STONE));
        assertEquals(0, InventoryItemCountPlaceholder.count(inventory, Items.DIRT));
        assertEquals(72, InventoryItemCountPlaceholder.count(inventory, null));
    }

}
