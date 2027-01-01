package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.advancements.triggers.ImpossibleTrigger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class AdvancementUnlocksTest {

    private final List<AdvancementHolder> unlocked = new ArrayList<>();
    private ClientAdvancements advancements;
    private AdvancementHolder diamonds;
    private EventType.Listener listener;

    @BeforeAll
    static void loadRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void joinWorld() {
        this.advancements = new ClientAdvancements(TestInstances.allocate(Minecraft.class), null);
        this.diamonds = builder().display(Items.DIAMOND, Component.literal("Diamonds!"), Component.literal("Acquire diamonds"), AdvancementType.TASK, true, true, false).build(Identifier.parse("test:diamonds"));
        this.listener = PlayerEvents.ADVANCEMENT_UNLOCKED.listen(this.unlocked::add);
    }

    @AfterEach
    void removeListener() {
        this.listener.remove();
    }

    private static Advancement.Builder builder() {
        return Advancement.Builder.advancement().addCriterion("done", CriteriaTriggers.IMPOSSIBLE.createCriterion(new ImpossibleTrigger.TriggerInstance()));
    }

    private static Map<Identifier, AdvancementProgress> progress(AdvancementHolder advancement, boolean done) {
        AdvancementProgress progress = new AdvancementProgress();
        progress.update(advancement.value().requirements());
        if (done) progress.grantProgress("done");
        return Map.of(advancement.id(), progress);
    }

    /** Does the same as the mixin. */
    private void receive(boolean reset, List<AdvancementHolder> added, Set<Identifier> removed, Map<Identifier, AdvancementProgress> progress) {
        List<ClientboundUpdateAdvancementsPacket.PositionedAdvancement> positioned = added.stream().map(advancement -> new ClientboundUpdateAdvancementsPacket.PositionedAdvancement(advancement, 0.0F, 0.0F)).toList();
        ClientboundUpdateAdvancementsPacket packet = new ClientboundUpdateAdvancementsPacket(reset, positioned, removed, progress, false);
        Set<Identifier> candidates = AdvancementUnlocks.findCandidates(packet, this.advancements.tree(), this.advancements.progress());
        this.advancements.update(packet);
        AdvancementUnlocks.fireUnlocked(candidates, this.advancements.tree(), this.advancements.progress());
    }

    @Test
    void finishedOnesAfterJoiningAreNotNew() {
        this.receive(true, List.of(this.diamonds), Set.of(), progress(this.diamonds, true));
        this.receive(false, List.of(), Set.of(), progress(this.diamonds, true));
        assertEquals(List.of(), this.unlocked);
    }

    @Test
    void finishedOnesOnlyCountOnce() {
        this.receive(true, List.of(this.diamonds), Set.of(), Map.of());
        this.receive(false, List.of(), Set.of(), progress(this.diamonds, false));
        assertEquals(List.of(), this.unlocked);
        this.receive(false, List.of(), Set.of(), progress(this.diamonds, true));
        this.receive(false, List.of(), Set.of(), progress(this.diamonds, true));
        assertEquals(List.of(this.diamonds), this.unlocked);
    }

    @Test
    void countsAgainAfterLosingIt() {
        this.receive(true, List.of(this.diamonds), Set.of(), progress(this.diamonds, true));
        this.receive(false, List.of(), Set.of(), progress(this.diamonds, false));
        this.receive(false, List.of(), Set.of(), progress(this.diamonds, true));
        assertEquals(List.of(this.diamonds), this.unlocked);
    }

    @Test
    void hiddenOnesDisappearWithoutProgress() {
        this.receive(true, List.of(), Set.of(), Map.of());
        this.receive(false, List.of(this.diamonds), Set.of(), progress(this.diamonds, true));
        this.receive(false, List.of(), Set.of(this.diamonds.id()), Map.of());
        this.receive(false, List.of(this.diamonds), Set.of(), progress(this.diamonds, true));
        assertEquals(List.of(this.diamonds, this.diamonds), this.unlocked);
    }

    @Test
    void technicalAndUnknownOnesNeverCount() {
        AdvancementHolder recipe = builder().build(Identifier.parse("test:recipe"));
        this.receive(true, List.of(recipe), Set.of(), Map.of());
        this.receive(false, List.of(), Set.of(), progress(recipe, true));
        this.receive(false, List.of(), Set.of(), progress(this.diamonds, true));
        assertEquals(List.of(), this.unlocked);
    }

}
