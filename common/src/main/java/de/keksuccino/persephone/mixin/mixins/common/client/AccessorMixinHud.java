package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Hud.class)
public interface AccessorMixinHud {

    @Accessor("overlayMessageString") @Nullable Component get_overlayMessageString_Persephone();

    @Accessor("overlayMessageTime") int get_overlayMessageTime_Persephone();

    @Accessor("title") @Nullable Component get_title_Persephone();

    @Accessor("subtitle") @Nullable Component get_subtitle_Persephone();

    @Accessor("titleTime") int get_titleTime_Persephone();

    @Accessor("toolHighlightTimer") int get_toolHighlightTimer_Persephone();

    @Accessor("lastToolHighlight") ItemStack get_lastToolHighlight_Persephone();

}
