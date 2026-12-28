package de.keksuccino.persephone.item;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * No world gets loaded in tests, so this is the same situation as on the title screen.
 */
class ItemStackUtilsTest {

    @BeforeAll
    static void setUpMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void itemsHaveTheirRealComponentsWithoutAWorld() {
        ItemStack sword = ItemStackUtils.createDisplayStack(Items.DIAMOND_SWORD, 3);

        assertEquals(Items.DIAMOND_SWORD, sword.getItem());
        assertEquals(3, sword.getCount());
        assertTrue(sword.isDamageableItem());
        assertTrue(ItemStackUtils.createDisplayStack(Items.ENCHANTED_GOLDEN_APPLE).hasFoil());
        assertTrue(ItemStackUtils.createDisplayStack(Items.AIR).isEmpty());
    }

    @Test
    void itemsGetParsedWithTheirComponents() throws CommandSyntaxException {
        ItemStack sword = ItemStackUtils.parse(" diamond_sword[enchantments={sharpness:5},custom_name=\"Magic Sword\"] ", null);

        assertEquals(Items.DIAMOND_SWORD, sword.getItem());
        assertEquals("Magic Sword", sword.getHoverName().getString());
        assertEquals(1, sword.getEnchantments().size());
        assertEquals(Items.STICK, ItemStackUtils.parse("minecraft:stick", null).getItem());
    }

    @Test
    void componentsCanGetAddedToAnExistingStack() throws CommandSyntaxException {
        ItemStack stack = ItemStackUtils.createDisplayStack(Items.STICK, 2);
        ItemStackUtils.applyComponents(stack, "[enchantment_glint_override=true]", null);

        assertEquals(true, stack.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE));
        assertEquals(2, stack.getCount());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not_an_item", "stick[", "stick[unknown_thing=1]", "stick[damage=text]", "stick 5"})
    void invalidItemsFail(String text) {
        assertThrows(CommandSyntaxException.class, () -> ItemStackUtils.parse(text, null));
    }

    @Test
    void missingSlotsAreEmpty() {
        SimpleContainer inventory = new SimpleContainer(ItemStackUtils.createDisplayStack(Items.STICK, 5), ItemStack.EMPTY, ItemStackUtils.createDisplayStack(Items.APPLE, 2));

        assertEquals(Items.APPLE, InventoryUtils.getItem(inventory, 2).getItem());
        assertTrue(InventoryUtils.getItem(inventory, 3).isEmpty());
        assertTrue(InventoryUtils.getItem(inventory, -1).isEmpty());
        assertEquals(7, InventoryUtils.countItems(inventory));
    }

}
