package de.keksuccino.persephone.mixin.mixins.common.server;

import de.keksuccino.persephone.level.LevelTopicServer;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
public class MixinMinecraftServer {

    // TAIL, so it doesn't run while the server is paused because nobody is online
    @Inject(method = "tickServer", at = @At("TAIL"))
    private void after_tickServer_Persephone(BooleanSupplier haveTime, CallbackInfo info) {
        LevelTopicServer.tick();
    }

}
