package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.item.ItemStackUtils;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ItemHoverDetectorTest {

    private final SimpleContainer container = new SimpleContainer(3);
    private final Slot stone = new Slot(this.container, 0, 0, 0, Slot.Section.CONTAINER);
    private final Slot otherStone = new Slot(this.container, 1, 0, 0, Slot.Section.CONTAINER);
    private final Slot empty = new Slot(this.container, 2, 0, 0, Slot.Section.CONTAINER);
    private final ItemHoverDetector detector = new ItemHoverDetector();

    @BeforeAll
    static void setUpMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void fillSlots() {
        this.container.setItem(0, ItemStackUtils.createDisplayStack(Items.STONE, 5));
        this.container.setItem(1, ItemStackUtils.createDisplayStack(Items.STONE, 5));
    }

    @Test
    void everySlotWithAnItemCountsOnce() {
        assertNull(this.detector.update(null));
        assertNotNull(this.detector.update(this.stone));
        assertNull(this.detector.update(this.stone));
        assertNotNull(this.detector.update(this.otherStone));
        assertNull(this.detector.update(this.empty));
        assertNotNull(this.detector.update(this.otherStone));
    }

    @Test
    void whatIsAlreadyHoveredAtTheStartIsNoEvent() {
        assertNull(this.detector.update(this.stone));
        assertNull(this.detector.update(this.stone));
        assertNotNull(this.detector.update(this.otherStone));
    }

    @Test
    void itemsThatChangeUnderTheMouseCountUnlessItIsOnlyTheAmount() {
        this.detector.update(null);
        ItemStack hovered = this.detector.update(this.stone);
        this.stone.getItem().setCount(1);
        assertNull(this.detector.update(this.stone));
        assertEquals(5, hovered.getCount());
        // The game changes items in place
        this.stone.getItem().set(DataComponents.CUSTOM_NAME, Component.literal("Rock"));
        assertNotNull(this.detector.update(this.stone));
        this.container.setItem(0, ItemStackUtils.createDisplayStack(Items.DIRT));
        assertSame(Items.DIRT, this.detector.update(this.stone).getItem());
    }

}
