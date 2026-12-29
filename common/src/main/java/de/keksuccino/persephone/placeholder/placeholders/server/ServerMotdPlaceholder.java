package de.keksuccino.persephone.placeholder.placeholders.server;

import de.keksuccino.persephone.level.ServerInfo;
import de.keksuccino.persephone.level.ServerStatusCache;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.TextSplitter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * One of the two lines of a server's description.
 */
public final class ServerMotdPlaceholder extends BuiltInPlaceholder {

    private static final int LINES = 2;
    private static final Parameter LINE = Parameter.builder("line", ParameterType.INTEGER).range(1, LINES).defaultValue("1").build();

    public ServerMotdPlaceholder() {
        super("server_motd", Category.SERVER, PlaceholderAvailability.EVERYWHERE, SharedParameters.SERVER, LINE);
        this.withLegacyIdentifiers("servermotd");
    }

    /**
     * @return NULL without an address or a valid line, so the text shows that something is wrong with the placeholder.
     */
    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String address = dps.getValue(SharedParameters.SERVER);
        Integer line = dps.tryGetInt(LINE);
        if ((address == null) || (line == null)) return null;
        ServerInfo info = ServerStatusCache.get(address);
        return (info.state() != ServerInfo.State.PINGING) ? getLine(info.motd().getString(), line) : "";
    }

    /**
     * @param line Starts with 1. Too low and too high ones return the first and the last line.
     */
    @NotNull
    static String getLine(@NotNull String motd, int line) {
        List<String> lines = TextSplitter.split(motd, "\n");
        int index = Math.clamp(line, 1, LINES) - 1;
        return (index < lines.size()) ? lines.get(index) : "";
    }

    @Override
    public boolean isClientOnly() {
        return true;
    }

}
