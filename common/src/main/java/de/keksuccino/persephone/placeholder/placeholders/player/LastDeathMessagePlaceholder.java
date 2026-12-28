package de.keksuccino.persephone.placeholder.placeholders.player;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.player.PlayerDeath;
import de.keksuccino.persephone.player.PlayerDeaths;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * The message of the last death of the player since the game started, as text or as JSON component.
 */
public final class LastDeathMessagePlaceholder extends BuiltInPlaceholder {

    private static final String AS_JSON = "as_json_component";

    private final Supplier<PlayerDeath> lastDeath;
    @Nullable
    private volatile DeathText lastText;

    public LastDeathMessagePlaceholder() {
        this(PlayerDeaths::getLast);
    }

    LastDeathMessagePlaceholder(@NotNull Supplier<PlayerDeath> lastDeath) {
        super("lastdeathmessage", PlaceholderCategory.PLAYER, AS_JSON, "false");
        this.lastDeath = Objects.requireNonNull(lastDeath);
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        PlayerDeath death = this.lastDeath.get();
        if (death == null) return "";
        return dps.getBoolean(AS_JSON, false) ? death.json() : this.getText(death);
    }

    /**
     * Unlike {@link PlayerDeath#plainText()}, this keeps formatting codes in the message, which some servers use. Keeps the text until the next death, so it doesn't change with the language.
     */
    @NotNull
    private String getText(@NotNull PlayerDeath death) {
        DeathText text = this.lastText;
        if ((text == null) || (text.death() != death)) {
            text = new DeathText(death, death.message().getString());
            this.lastText = text;
        }
        return text.text();
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

    private record DeathText(@NotNull PlayerDeath death, @NotNull String text) {
    }

}
