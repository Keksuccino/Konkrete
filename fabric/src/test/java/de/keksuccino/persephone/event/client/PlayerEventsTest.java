package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.placeholder.LocalVariables;
import de.keksuccino.persephone.player.PlayerDeath;
import de.keksuccino.persephone.testing.TestLevel;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class PlayerEventsTest {

    @BeforeAll
    static void loadRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** All variables of the event in their order, with {@code |} between them. */
    private static <T> String getVariables(EventType<T> event, T data) {
        List<String> values = new ArrayList<>();
        EventType.Listener listener = EventTrigger.of(event).listen(context -> {
            LocalVariables variables = context.getVariables();
            event.getVariables().forEach(variable -> values.add(variables.get(variable.getName())));
        });
        event.fire(data);
        listener.remove();
        return String.join("|", values);
    }

    private static DamageSource source(ResourceKey<DamageType> type, boolean drowning) {
        return new DamageSource(Holder.Reference.createStandAlone(new HolderOwner<>() {}, type)) {

            @Override
            public boolean is(TagKey<DamageType> tag) {
                return drowning && (tag == DamageTypeTags.IS_DROWNING);
            }

        };
    }

    // ---------------------------------------- Variables ----------------------------------------

    @Test
    void variablesOfDeaths() {
        PlayerDeath death = new PlayerDeath(Component.literal("Steve fell"), "Steve fell", "\"Steve fell\"", Level.NETHER, new Vec3(1.5D, 64.0D, -3.0D));
        assertEquals("2|Steve fell|\"Steve fell\"|1.5|64|-3|minecraft:the_nether", getVariables(PlayerEvents.DIED, new PlayerEvents.Death(death, 71_999L)));
    }

    @Test
    void variablesOfDeathsWithoutMessage() {
        PlayerDeath death = new PlayerDeath(Component.empty(), "", "\"\"", Level.OVERWORLD, Vec3.ZERO);
        assertEquals("0|||0|0|0|minecraft:overworld", getVariables(PlayerEvents.DIED, new PlayerEvents.Death(death, 23_999L)));
    }

    @Test
    void variablesOfDamage() {
        assertEquals("2.7|minecraft:fall|false|", getVariables(PlayerEvents.DAMAGE_TAKEN, new PlayerEvents.Damage(20.0F - 17.3F, source(DamageTypes.FALL, false), false)));
        assertEquals("4||true|", getVariables(PlayerEvents.DAMAGE_TAKEN, new PlayerEvents.Damage(4.0F, null, true)));
    }

    @Test
    void attackerIsTheEntityThatCausedTheDamage() {
        TestLevel level = TestLevel.create();
        DamageSource source = new DamageSource(Holder.direct(new DamageType("test", 0.0F)), null, level.addPlayer(Vec3.ZERO));
        assertEquals("1||false|minecraft:player", getVariables(PlayerEvents.DAMAGE_TAKEN, new PlayerEvents.Damage(1.0F, source, false)));
    }

    @Test
    void variablesOfExperience() {
        PlayerEvents.Experience less = new PlayerEvents.Experience(300, 14, 0.9F);
        PlayerEvents.Experience more = new PlayerEvents.Experience(315, 15, 0.0F);
        assertEquals("315|300|15|14|true", getVariables(PlayerEvents.EXPERIENCE_CHANGED, new PlayerEvents.ExperienceChange(less, more)));
        assertEquals("300|315|14|15|false", getVariables(PlayerEvents.EXPERIENCE_CHANGED, new PlayerEvents.ExperienceChange(more, less)));
    }

    @Test
    void variablesOfEffects() {
        assertEquals("minecraft:speed|positive|2|600", getVariables(PlayerEvents.EFFECT_GAINED, new MobEffectInstance(MobEffects.SPEED, 600, 1)));
        assertEquals("minecraft:poison|negative|1|", getVariables(PlayerEvents.EFFECT_GAINED, new MobEffectInstance(MobEffects.POISON, MobEffectInstance.INFINITE_DURATION)));
        assertEquals("minecraft:glowing|neutral|1", getVariables(PlayerEvents.EFFECT_LOST, new MobEffectInstance(MobEffects.GLOWING, 5)));
    }

    @Test
    void variablesOfAdvancements() {
        Advancement.Builder builder = Advancement.Builder.advancement().display(Items.DIAMOND, Component.literal("Title"), Component.literal("Text"), AdvancementType.CHALLENGE, true, true, false);
        assertEquals("test:one|Title|Text|minecraft:diamond|challenge", getVariables(PlayerEvents.ADVANCEMENT_UNLOCKED, builder.build(Identifier.parse("test:one"))));
    }

    // ---------------------------------------- States ----------------------------------------

    @Test
    void drowningNeedsDamageAndEndsWithAir() {
        DamageSource drowning = source(DamageTypes.DROWN, true);
        DamageSource other = source(DamageTypes.FALL, false);
        assertFalse(PlayerEvents.isDrowning(0, null, false));
        assertFalse(PlayerEvents.isDrowning(0, other, false));
        assertFalse(PlayerEvents.isDrowning(300, drowning, false));
        assertTrue(PlayerEvents.isDrowning(0, drowning, false));
        // Something else hurts the player in between
        assertTrue(PlayerEvents.isDrowning(-10, other, true));
        assertFalse(PlayerEvents.isDrowning(1, drowning, true));
    }

    @Test
    void smallCorrectionsDoNotEndBeingFrozen() {
        assertFalse(PlayerEvents.isFullyFrozen(139, 140, false));
        assertTrue(PlayerEvents.isFullyFrozen(140, 140, false));
        assertTrue(PlayerEvents.isFullyFrozen(138, 140, true));
        assertFalse(PlayerEvents.isFullyFrozen(100, 140, true));
    }

}
