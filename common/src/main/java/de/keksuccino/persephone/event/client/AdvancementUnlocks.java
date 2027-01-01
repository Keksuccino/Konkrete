package de.keksuccino.persephone.event.client;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementNode;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.AdvancementTree;
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds the advancements that the player unlocks, by comparing what the game knew before and after an update of the server. An update that has a finished advancement in it isn't enough, because the server also sends the progress of
 * finished ones, for example when the player gets another one of their criteria.
 */
@ApiStatus.Internal
public final class AdvancementUnlocks {

    private AdvancementUnlocks() {
    }

    /**
     * Has to get called before the game applies the update.
     *
     * @return All advancements of the update that weren't finished until now.
     */
    @NotNull
    public static Set<Identifier> findCandidates(@NotNull ClientboundUpdateAdvancementsPacket packet, @NotNull AdvancementTree tree, @NotNull Map<AdvancementHolder, AdvancementProgress> progress) {
        // The server sends everything again after joining and after reloading data packs, so nothing in there is new
        if (packet.shouldReset() || !PlayerEvents.ADVANCEMENT_UNLOCKED.hasListeners()) return Set.of();
        Set<Identifier> candidates = new HashSet<>();
        for (Identifier id : packet.progress().keySet()) {
            // Ones that were hidden until now aren't in the tree, but the game can still have old progress of them from before someone took them away again
            AdvancementNode node = tree.get(id);
            AdvancementProgress oldProgress = (node != null) ? progress.get(node.holder()) : null;
            if ((oldProgress == null) || !oldProgress.isDone()) candidates.add(id);
        }
        return candidates;
    }

    /**
     * Has to get called after the game applied the update.
     */
    public static void fireUnlocked(@NotNull Set<Identifier> candidates, @NotNull AdvancementTree tree, @NotNull Map<AdvancementHolder, AdvancementProgress> progress) {
        if (candidates.isEmpty()) return;
        List<AdvancementHolder> unlocked = new ArrayList<>();
        for (Identifier id : candidates) {
            AdvancementNode node = tree.get(id);
            // The ones without a display are only technical, like the ones that unlock recipes
            if ((node == null) || node.advancement().display().isEmpty()) continue;
            AdvancementProgress newProgress = progress.get(node.holder());
            if ((newProgress != null) && newProgress.isDone()) unlocked.add(node.holder());
        }
        // At the end, because listeners can leave the world, and that changes the tree
        unlocked.forEach(PlayerEvents.ADVANCEMENT_UNLOCKED::fire);
    }

}
