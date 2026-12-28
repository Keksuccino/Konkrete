package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractContainerScreen.class)
public interface AccessorMixinAbstractContainerScreen {

    @Invoker("getHoveredSlot") @Nullable SlotWidget invoke_getHoveredSlot_Persephone();

}
