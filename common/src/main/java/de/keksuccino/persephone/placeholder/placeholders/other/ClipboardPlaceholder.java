package de.keksuccino.persephone.placeholder.placeholders.other;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The text in the clipboard, or an empty text if there is something else in it.
 */
public final class ClipboardPlaceholder extends BuiltInPlaceholder {

    private final AtomicBoolean readRequested = new AtomicBoolean(false);
    private volatile String lastContent = "";

    public ClipboardPlaceholder() {
        super("clipboard_content", Category.SYSTEM, PlaceholderAvailability.EVERYWHERE);
    }

    /**
     * SDL only allows reading the clipboard in the main thread. All other threads get the last known content, which is at most one frame old if they ask for it regularly.
     */
    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        if (Minecraft.getInstance().isSameThread()) {
            this.read();
        } else if (this.readRequested.compareAndSet(false, true)) {
            ClientExecutor.INSTANCE.execute(this::read);
        }
        return this.lastContent;
    }

    private void read() {
        this.readRequested.set(false);
        this.lastContent = Objects.requireNonNullElse(Minecraft.getInstance().keyboardHandler.getClipboard(), "");
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
