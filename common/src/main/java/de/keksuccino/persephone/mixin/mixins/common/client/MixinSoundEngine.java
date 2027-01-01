package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import de.keksuccino.persephone.event.client.AudioEvents;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SoundEngine.class)
public class MixinSoundEngine {

    // At this point, the game already picked the file of the sound, and didn't check the volume yet. Only reads the range. On NeoForge, this part of "play" is in "playWithoutEvent", which only exists there.
    @ModifyExpressionValue(method = {"play", "playWithoutEvent"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resources/sounds/Sound;getAttenuationDistance(F)F"))
    private float after_getAttenuationDistance_in_play_Persephone(float range, @Local(argsOnly = true) SoundInstance sound) {
        AudioEvents.onSoundStarted(sound, range);
        return range;
    }

}
