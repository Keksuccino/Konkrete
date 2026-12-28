package de.keksuccino.persephone.config.gui;

import de.keksuccino.persephone.config.options.ModOptions;
import de.keksuccino.persephone.config.options.Option;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class OptionControlsTest {

    @TempDir
    Path directory;

    @Test
    void enumsAndAllowedValuesHaveChoices() {
        ModOptions options = this.options();

        assertEquals(List.of(Side.LEFT, Side.CENTER, Side.RIGHT), OptionControls.findChoices(options.option("all", Side.CENTER)));
        assertEquals(List.of(Side.LEFT, Side.RIGHT), OptionControls.findChoices(options.define("some", Side.LEFT).limits(side -> side == Side.CENTER ? null : side).create()));
        assertEquals(List.of(4, 2), OptionControls.findChoices(options.define("numbers", 2).allowedValues(4, 2).create()));
        assertNull(OptionControls.findChoices(options.option("text", "")));
    }

    @Test
    void choicesStartAgainAfterTheLastOne() {
        assertEquals("b", OptionControls.nextChoice(List.of("a", "b"), "a"));
        assertEquals("a", OptionControls.nextChoice(List.of("a", "b"), "b"));
        assertEquals("a", OptionControls.nextChoice(List.of("a", "b"), "unknown"));
    }

    @Test
    void inputOutsideOfTheLimitsIsInvalid() {
        Option<Integer> option = this.options().define("number", 50).range(10, 100).create();

        assertEquals(Optional.of(25), this.parse(option, "25"));
        assertEquals(Optional.empty(), this.parse(option, "2"));
        assertEquals(Optional.empty(), this.parse(option, "-"));
        assertEquals(Optional.of(30L), this.parse(this.options().option("long", 0L), "30"));
        assertEquals(Optional.of(1.5D), this.parse(this.options().option("double", 0.0D), "1.5"));
        assertEquals(Optional.of(""), this.parse(this.options().option("text", "a"), ""));
        assertThrows(IllegalArgumentException.class, () -> OptionControls.findParser(List.of()));
    }

    @Test
    void numbersAreShownWithoutUselessZeros() {
        assertEquals("0.05", OptionControls.formatNumber(0.05F));
        assertEquals("1", OptionControls.formatNumber(1.0D));
        assertEquals("100", OptionControls.formatNumber(100));
        assertEquals("0.0001", OptionControls.formatNumber(0.0001D));
    }

    @SuppressWarnings("unchecked")
    private <T> Optional<T> parse(Option<T> option, String text) {
        return OptionControls.parseInput(option, (Function<String, T>) OptionControls.findParser(option.getDefaultValue()), text);
    }

    private ModOptions options() {
        return new ModOptions(this.directory.resolve("options.json")) {
        };
    }

    private enum Side {

        LEFT,
        CENTER {
            @Override
            public String toString() {
                return "middle";
            }
        },
        RIGHT

    }

}
