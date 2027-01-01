package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LocalPlayer.class)
public interface AccessorMixinLocalPlayer {

    /**
     * @reason Is FALSE until the server sent the health of this player object the first time.
     */
    @Accessor("flashOnSetHealth") boolean get_flashOnSetHealth_Persephone();

}
