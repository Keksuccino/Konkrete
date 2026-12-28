package de.keksuccino.persephone.options;

import com.mojang.serialization.Codec;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sun.reflect.ReflectionFactory;
import java.lang.reflect.Field;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Uses the real code of {@link Options}, because the names of its private parts can change with every Minecraft version. Its constructor needs a running game, so the fields get filled by hand.
 */
class MinecraftOptionsTest {

    private final OptionInstance<Boolean> autoJump = OptionInstance.createBoolean("test", true);
    private final OptionInstance<Integer> framerateLimit = new OptionInstance<>("test", OptionInstance.noTooltip(), (caption, value) -> caption, new OptionInstance.IntRange(1, 10), 5, OptionInstance.NO_ACTION);
    private final OptionInstance<String> soundDevice = new OptionInstance<>("test", OptionInstance.noTooltip(), (caption, value) -> caption, new OptionInstance.Enum<>(List.of("", "Some Device (USB)"), Codec.STRING), "Some Device (USB)", OptionInstance.NO_ACTION);

    private Options options;
    private Map<String, MinecraftOption> optionsByName;

    @BeforeEach
    void createOptions() throws ReflectiveOperationException {
        this.options = (Options) ReflectionFactory.getReflectionFactory().newConstructorForSerialization(Options.class, Object.class.getConstructor()).newInstance();
        this.setField("autoJump", this.autoJump);
        this.setField("framerateLimit", this.framerateLimit);
        this.setField("soundDevice", this.soundDevice);
        this.setField("keyMappings", new KeyMapping[0]);
        this.setField("soundSourceVolumes", new EnumMap<>(SoundSource.class));
        this.setField("modelParts", EnumSet.of(PlayerModelPart.HAT));
        this.options.languageCode = "en_us";
        this.options.pauseOnLostFocus = true;
        this.options.overrideWidth = 1280;
        this.options.resourcePacks = List.of("vanilla", "file/pack.zip");
        this.optionsByName = MinecraftOptions.findOptions(this.options);
    }

    @Test
    void readsAllKindsOfOptions() {
        assertSame(this.autoJump, this.optionsByName.get("autoJump").getOptionInstance());
        assertEquals("true", this.optionsByName.get("autoJump").get());
        assertEquals("5", this.optionsByName.get("maxFps").get());
        assertEquals("\"Some Device (USB)\"", this.optionsByName.get("soundDevice").get());
        assertEquals("Some Device (USB)", this.optionsByName.get("soundDevice").getText());
        assertEquals("en_us", this.optionsByName.get("lang").get());
        assertEquals("true", this.optionsByName.get("pauseOnLostFocus").get());
        assertEquals("1280", this.optionsByName.get("overrideWidth").get());
        assertEquals("[\"vanilla\",\"file/pack.zip\"]", this.optionsByName.get("resourcePacks").get());
        assertEquals("true", this.optionsByName.get("modelPart_hat").get());
        assertEquals("false", this.optionsByName.get("modelPart_cape").get());
        assertNull(this.optionsByName.get("lang").getOptionInstance());
        assertNull(this.optionsByName.get("unknown"));
    }

    @Test
    void changesOptionsThatOnlyAreFields() {
        assertTrue(this.optionsByName.get("lang").set("de_de"));
        assertTrue(this.optionsByName.get("pauseOnLostFocus").set("false"));
        assertTrue(this.optionsByName.get("overrideWidth").set("0"));
        assertTrue(this.optionsByName.get("resourcePacks").set("[\"vanilla\"]"));
        assertTrue(this.optionsByName.get("modelPart_hat").set("false"));
        assertTrue(this.optionsByName.get("modelPart_cape").set("TRUE"));
        assertEquals("de_de", this.options.languageCode);
        assertFalse(this.options.pauseOnLostFocus);
        assertEquals(0, this.options.overrideWidth);
        assertEquals(List.of("vanilla"), this.options.resourcePacks);
        assertFalse(this.options.isModelPartEnabled(PlayerModelPart.HAT));
        assertTrue(this.options.isModelPartEnabled(PlayerModelPart.CAPE));
        assertEquals("de_de", this.optionsByName.get("lang").get());
    }

    @Test
    void invalidValuesChangeNothing() {
        assertFalse(this.optionsByName.get("pauseOnLostFocus").set("yes"));
        assertFalse(this.optionsByName.get("overrideWidth").set("wide"));
        assertFalse(this.optionsByName.get("resourcePacks").set("[not closed"));
        assertFalse(this.optionsByName.get("autoJump").set("maybe"));
        assertFalse(this.optionsByName.get("autoJump").set("[broken"));
        assertFalse(this.optionsByName.get("maxFps").set("100"));
        // Minecraft's own codec for ranges allows this one, but the option doesn't
        assertFalse(this.optionsByName.get("maxFps").set("11"));
        assertFalse(this.optionsByName.get("soundDevice").set("Another Device"));
        assertTrue(this.options.pauseOnLostFocus);
        assertEquals(1280, this.options.overrideWidth);
        assertEquals(List.of("vanilla", "file/pack.zip"), this.options.resourcePacks);
        assertTrue(this.autoJump.get());
        assertEquals(5, this.framerateLimit.get());
    }

    @Test
    void keepsTheOrderOfTheOptionsFile() {
        List<String> names = this.optionsByName.values().stream().map(MinecraftOption::getName).toList();
        assertTrue(names.indexOf("maxFps") < names.indexOf("autoJump"));
        assertTrue(names.indexOf("autoJump") < names.indexOf("lang"));
        assertTrue(names.indexOf("lang") < names.indexOf("modelPart_hat"));
    }

    private void setField(String name, Object value) throws ReflectiveOperationException {
        Field field = Options.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(this.options, value);
    }

}
