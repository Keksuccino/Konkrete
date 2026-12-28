package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.api.device.GpuSurface;
import de.keksuccino.persephone.level.LastLevel;
import de.keksuccino.persephone.level.LastLevelTracker;
import de.keksuccino.persephone.level.LevelSessions;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.threading.ClientExecutor;
import de.keksuccino.persephone.window.WindowTitle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.nio.file.Path;
import java.util.Optional;

@Mixin(Minecraft.class)
public class MixinMinecraft {

    @Shadow @Final private GpuSurface windowSurface;

    @Inject(method = "runTick", at = @At("HEAD"))
    private void before_runTick_Persephone(CallbackInfo info) {
        ClientExecutor.INSTANCE.runTasks();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void before_tick_Persephone(CallbackInfo info) {
        ClientExecutor.TICK_START.runTasks();
        ClientHooks.TICK_START.run();
    }

    // RETURN instead of TAIL, so ticks that end early count too
    @Inject(method = "tick", at = @At("RETURN"))
    private void after_tick_Persephone(CallbackInfo info) {
        ClientHooks.TICK_END.run();
        ClientExecutor.TICK_END.runTasks();
    }

    @Inject(method = "renderFrame", at = @At("HEAD"))
    private void before_renderFrame_Persephone(boolean advanceGameTime, CallbackInfo info) {
        // Vanilla does nothing if another frame is still running, for example if a widget disconnects from a server while it gets drawn. Freeing textures at that point would break the running frame.
        if (!this.windowSurface.isAcquired()) ClientHooks.FRAME_START.run();
    }

    /** @reason Shows the window title that a mod set instead of the one of vanilla (see WindowTitle). */
    @ModifyReturnValue(method = "createTitle", at = @At("RETURN"))
    private String modify_createTitle_Persephone(String title) {
        return WindowTitle.apply(title);
    }

    // Not HEAD, because the method leaves the current world first, which still needs its own data
    @Inject(method = "doWorldLoad", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;disconnectWithProgressScreen()V", shift = At.Shift.AFTER))
    private void after_disconnect_in_doWorldLoad_Persephone(LevelStorageSource.LevelStorageAccess levelAccess, PackRepository packRepository, WorldStem worldStem, Optional<GameRules> gameRules, boolean newWorld, CallbackInfo info) {
        Path directory = levelAccess.getLevelDirectory().path();
        LevelSessions.onLocalWorldLoading(directory, newWorld);
        LastLevelTracker.onJoining(LastLevel.local(directory));
    }

    // HEAD, so listeners can still use the world, the player and the integrated server
    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("HEAD"))
    private void before_disconnect_Persephone(Screen screen, boolean keepResourcePacks, boolean stopSound, CallbackInfo info) {
        LevelSessions.onLeaving();
    }

    // Servers use this to send players to another server behind the same address, without disconnecting them
    @Inject(method = "clearClientLevel", at = @At("HEAD"))
    private void before_clearClientLevel_Persephone(Screen screen, CallbackInfo info) {
        LevelSessions.onLeaving();
    }

    /** @reason Lets Persephone and its mods free their resources while the window, the GPU device and the sound engine still exist. */
    @Inject(method = "close", at = @At("HEAD"))
    private void before_close_Persephone(CallbackInfo info) {
        ClientHooks.runShutdown();
    }

}
