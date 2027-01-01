package de.keksuccino.persephone.hud.trace;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Something that is no method but still has its own place in the code path, like a HUD layer that a mod registered with Fabric API or NeoForge. Create one object for every such thing and keep it, because
 * every new one is a new place in the path.
 */
@ApiStatus.Internal
public final class TraceScope {

    private final Object content;
    final int marker;

    /**
     * @param content what the scope stands for. Its class tells what kind of scope it is.
     * @param modId the mod that it belongs to
     * @param name only for the text of the path, for example in debug views
     */
    public TraceScope(@NotNull Object content, @NotNull String modId, @NotNull String name) {
        this.content = content;
        this.marker = HudTrace.register(new TraceMarker(TraceMarker.Kind.SCOPE, modId, name, "", "", List.of(), null), this);
    }

    @NotNull
    public Object getContent() {
        return this.content;
    }

}
