package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.gui.components.SubtitleOverlay;
import net.minecraft.client.gui.components.spectator.SpectatorGui;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.contextualbar.ExperienceBar;
import net.minecraft.client.gui.contextualbar.JumpableVehicleBar;
import net.minecraft.client.gui.contextualbar.LocatorBar;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Empty on purpose. Mixin only processes classes that have a mixin, and {@link de.keksuccino.persephone.hud.weave.WeaveExtension} can only add markers to classes that Mixin processes. So this makes sure that all
 * classes of the HUD get them, also if no other mixin needs the class.
 */
@Mixin(value = {Gui.class, Hud.class, ChatComponent.class, PlayerTabOverlay.class, BossHealthOverlay.class, SubtitleOverlay.class, DebugScreenOverlay.class, SpectatorGui.class, ToastManager.class, ExperienceBar.class, LocatorBar.class, JumpableVehicleBar.class}, targets = "net.minecraft.client.gui.components.toasts.ToastManager$ToastInstance")
public class MixinHudClasses {
}
