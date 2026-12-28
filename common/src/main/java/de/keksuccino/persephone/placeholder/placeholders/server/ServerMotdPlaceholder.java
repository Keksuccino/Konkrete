package de.keksuccino.persephone.placeholder.placeholders.server;

import de.keksuccino.persephone.level.ServerInfo;
import de.keksuccino.persephone.level.ServerStatusCache;
import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.text.TextSplitter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * One of the two lines of a server's description.
 */
public final class ServerMotdPlaceholder extends BuiltInPlaceholder {

    private static final String LINE = "line";
    private static final int LINES = 2;

    public ServerMotdPlaceholder() {
        super("servermotd", PlaceholderCategory.SERVER, ServerInfoPlaceholder.ADDRESS, ServerInfoPlaceholder.EXAMPLE_ADDRESS, LINE, "1");
    }

    /**
     * @return NULL without an address or a valid line, so the text shows that something is wrong with the placeholder.
     */
    @Override
    @Nullable
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        String address = dps.getValue(ServerInfoPlaceholder.ADDRESS);
        Integer line = MathUtils.tryParseInt(dps.getValue(LINE));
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
