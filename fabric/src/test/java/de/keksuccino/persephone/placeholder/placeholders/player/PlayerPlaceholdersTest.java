package de.keksuccino.persephone.placeholder.placeholders.player;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import de.keksuccino.persephone.player.PlayerDeath;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerPlaceholdersTest {

    @BeforeAll
    static void registerPlaceholders() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        PlayerPlaceholders.registerAll();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"playername | {}", "playeruuid | {}", "lastdeathmessage | {as_json_component=false}"})
    void placeholdersKeepTheirValues(String id, String exampleValues) {
        Placeholder placeholder = PlaceholderRegistry.getPlaceholder(id);

        assertEquals(exampleValues, placeholder.getDefaultPlaceholderString().values.toString());
        assertTrue(placeholder.canRunAsync());
        assertTrue(placeholder.isClientOnly());
    }

    @Test
    void deathMessagesKeepTheirFormattingCodesUntilTheNextDeath() {
        AtomicReference<PlayerDeath> lastDeath = new AtomicReference<>();
        LastDeathMessagePlaceholder placeholder = new LastDeathMessagePlaceholder(lastDeath::get);
        DeserializedPlaceholderString text = DeserializedPlaceholderString.of("lastdeathmessage");
        DeserializedPlaceholderString json = DeserializedPlaceholderString.of("lastdeathmessage", "as_json_component", "true");

        assertEquals("", placeholder.getReplacementFor(text));
        assertEquals("", placeholder.getReplacementFor(json));

        lastDeath.set(createDeath("§cSteve died"));
        assertEquals("§cSteve died", placeholder.getReplacementFor(text));
        assertEquals("json of §cSteve died", placeholder.getReplacementFor(json));

        lastDeath.set(createDeath("Steve fell"));
        assertEquals("Steve fell", placeholder.getReplacementFor(text));
    }

    private static PlayerDeath createDeath(String message) {
        return new PlayerDeath(Component.literal(message), "without codes", "json of " + message, Level.OVERWORLD, Vec3.ZERO);
    }

}
