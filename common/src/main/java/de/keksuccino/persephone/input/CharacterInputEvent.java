package de.keksuccino.persephone.input;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A single typed character. Text from an input method editor (IME) or the emoji picker of the system also arrives one character at a time.
 */
public final class CharacterInputEvent extends InputEvent {

    private final CharacterEvent event;

    CharacterInputEvent(@Nullable Screen screen, @NotNull CharacterEvent event) {
        super(screen);
        this.event = event;
    }

    /**
     * @return Vanilla's own event.
     */
    @NotNull
    public CharacterEvent getEvent() {
        return this.event;
    }

    /**
     * @return A Unicode code point, which doesn't always fit into a {@code char}, for example for emojis.
     */
    public int getCodePoint() {
        return this.event.codepoint();
    }

}
