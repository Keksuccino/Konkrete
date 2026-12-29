package de.keksuccino.persephone.parameter;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.util.Locale;

/**
 * What a number stands for, so user interfaces can show {@code 80%} instead of {@code 80}.
 */
public enum NumberUnit {

    PERCENT,
    MILLISECONDS,
    SECONDS,
    TICKS,
    PIXELS,
    DEGREES,
    RADIANS;

    private final String localizationKey = "persephone.units." + this.name().toLowerCase(Locale.ROOT);

    /**
     * Adds the unit to the number, the way people write it in the current language.
     */
    @NotNull
    public String format(@NotNull String number) {
        return Component.translatable(this.localizationKey, number).getString();
    }

    @NotNull
    public String getLocalizationKey() {
        return this.localizationKey;
    }

}
