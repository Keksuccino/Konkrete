package de.keksuccino.persephone.level.entity;

import de.keksuccino.persephone.networking.PacketCodec;
import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EntityPacketsTest {

    private static final Holder<DamageType> ARROW = Holder.Reference.createStandAlone(new HolderOwner<>() {}, DamageTypes.ARROW);

    private final TeamLevel level = TestInstances.allocate(TeamLevel.class);
    private final Horse victim = this.createHorse();
    private final Horse attacker = this.createHorse();

    @BeforeAll
    static void createRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private Horse createHorse() {
        this.level.scoreboard = (this.level.scoreboard != null) ? this.level.scoreboard : new Scoreboard();
        return new Horse(EntityTypes.HORSE, this.level);
    }

    private EntityDeathsPacket.Killer die(DamageSource source) {
        return EntityDeathsPacket.Death.of(this.victim, source).killer();
    }

    // ---------------------------------------- Positions ----------------------------------------

    @Test
    void positionsAreShortAndAlwaysFitIntoJson() throws Exception {
        this.victim.setPosRaw(-12.3456789D, 64.0D, 29999999.98765D);
        EntitySpawnsPacket.Spawn spawn = EntitySpawnsPacket.Spawn.of(this.victim);
        assertEquals(new EntitySpawnsPacket.Spawn("minecraft:horse", this.victim.getUUID(), -12.346D, 64.0D, 29999999.988D), spawn);

        EntitySpawnsPacket packet = new EntitySpawnsPacket(Map.of("minecraft:overworld", List.of(spawn)));
        PacketCodec<EntitySpawnsPacket> codec = PacketCodec.json(EntitySpawnsPacket.class);
        assertEquals(packet, codec.decode(codec.encode(packet)));

        for (double broken : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) assertTrue(Double.isFinite(EntityBatch.round(broken)));
    }

    // ---------------------------------------- Killers ----------------------------------------

    @Test
    void killerIsWhoeverCausedTheDamage() {
        Horse arrow = this.createHorse();
        assertNull(this.die(new DamageSource(ARROW)));
        assertEquals(arrow.getUUID(), this.die(new DamageSource(ARROW, arrow, null)).uuid());
        assertEquals(this.attacker.getUUID(), this.die(new DamageSource(ARROW, arrow, this.attacker)).uuid());

        this.victim.setLastHurtByMob(this.attacker);
        assertEquals(this.attacker.getUUID(), this.die(new DamageSource(ARROW)).uuid());
        assertEquals(arrow.getUUID(), this.die(new DamageSource(ARROW, arrow, null)).uuid());
    }

    @Test
    void onlyRegisteredDamageHasAType() {
        assertEquals("minecraft:arrow", EntityDeathsPacket.Death.of(this.victim, new DamageSource(ARROW)).damageType());
        assertNull(EntityDeathsPacket.Death.of(this.victim, new DamageSource(Holder.direct(new DamageType("own", 0.0F)))).damageType());
    }

    @Test
    void onlyNamesThatTheClientCantKnowGetSent() {
        assertNull(this.getKillerName());
        this.attacker.setCustomName(Component.empty());
        assertEquals("", this.getKillerName());
        this.attacker.setCustomName(Component.literal("$$entity_key §cBella\" {\"placeholder\"}"));
        assertEquals("$$entity_key §cBella\" {\"placeholder\"}", this.getKillerName());

        this.attacker.setCustomName(null);
        PlayerTeam team = this.level.scoreboard.addPlayerTeam("red");
        team.setPlayerPrefix(Component.literal("[Red] "));
        this.level.scoreboard.addPlayerToTeam(this.attacker.getScoreboardName(), team);
        assertTrue(this.getKillerName().startsWith("[Red] "));
    }

    /** The network refuses packets with broken halves of emojis. */
    @Test
    void brokenNamesNeverStopThePacket() {
        Map.of("\uD83D", "?", "a\uDE00b", "a?b", "\uDE00\uD83D", "??", "😀ü§", "😀ü§").forEach((name, expected) -> {
            this.attacker.setCustomName(Component.literal(name));
            assertEquals(expected, this.getKillerName());
        });
    }

    @Test
    void longNamesGetCut() {
        // The limit is in the middle of an emoji here
        this.attacker.setCustomName(Component.literal("a" + "😀".repeat(5000)));
        assertEquals("a" + "😀".repeat(127) + "?", this.getKillerName());
    }

    @Test
    void deathsSurviveTheNetwork() throws Exception {
        PacketCodec<EntityDeathsPacket> codec = PacketCodec.json(EntityDeathsPacket.class);
        this.attacker.setCustomName(Component.literal("Bella 😀"));
        EntityDeathsPacket packet = new EntityDeathsPacket(Map.of("mymod:moon", List.of(EntityDeathsPacket.Death.of(this.victim, new DamageSource(ARROW, this.attacker)), EntityDeathsPacket.Death.of(this.victim, new DamageSource(ARROW)))));
        assertEquals(packet, codec.decode(codec.encode(packet)));
    }

    private String getKillerName() {
        return this.die(new DamageSource(ARROW, (Entity) this.attacker)).name();
    }

    private static final class TeamLevel extends ClientLevel {

        private Scoreboard scoreboard;

        private TeamLevel() {
            super(null, null, null, null, 0, 0, null, 0);
        }

        @Override
        public Scoreboard getScoreboard() {
            return this.scoreboard;
        }

    }

}
