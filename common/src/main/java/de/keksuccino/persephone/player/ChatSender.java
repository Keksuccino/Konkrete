package de.keksuccino.persephone.player;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.StringUtil;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Sends chat messages and commands as if the player typed them into the chat. Only works in the main thread of the client.
 */
public final class ChatSender {

    private ChatSender() {
    }

    /**
     * Sends the text as command if it starts with {@code /}, and as chat message otherwise.<br>
     * Servers kick players for characters that the chat doesn't allow, like {@code §} and line breaks, so these get removed. Chat messages also get cut after 256 characters,
     * because longer ones break the connection.<br><br>
     *
     * <b>Never pass on text from servers, other players or the web without checking it.</b> If it starts with {@code /}, it runs as a command with all permissions of the player, and without asking.
     * Spaces and forbidden characters before the slash don't prevent that, because they get removed first.<br><br>
     *
     * Unlike typed messages, the text doesn't get into the history of the chat that players see with the arrow keys.
     *
     * @return FALSE if the player is in no world, or if there is nothing to send. TRUE only means that the text got sent, the server can still reject it.
     */
    public static boolean send(@NotNull String text) {
        LocalPlayer player = Minecraft.getInstance().player;
        String message = normalize(text);
        if ((player == null) || message.isEmpty()) return false;
        if (message.startsWith("/")) {
            player.connection.sendCommand(message.substring(1));
        } else {
            player.connection.sendChat(message);
        }
        return true;
    }

    @NotNull
    static String normalize(@NotNull String text) {
        // Turns line breaks into spaces first, otherwise the words around them would stick together
        String message = StringUtil.filterText(StringUtils.normalizeSpace(text));
        return message.startsWith("/") ? message : StringUtil.trimChatMessage(message);
    }

}
