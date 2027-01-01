package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import de.keksuccino.persephone.event.client.AdvancementUnlocks;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.AdvancementTree;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import java.util.Map;
import java.util.Set;

@Mixin(ClientAdvancements.class)
public class MixinClientAdvancements {

    @Shadow @Final private AdvancementTree tree;
    @Shadow @Final private Map<AdvancementHolder, AdvancementProgress> progress;

    // Wraps the whole method, because only the state from before the update tells which advancements are new
    @WrapMethod(method = "update")
    private void wrap_update_Persephone(ClientboundUpdateAdvancementsPacket packet, Operation<Void> original) {
        Set<Identifier> candidates = AdvancementUnlocks.findCandidates(packet, this.tree, this.progress);
        original.call(packet);
        AdvancementUnlocks.fireUnlocked(candidates, this.tree, this.progress);
    }

}
