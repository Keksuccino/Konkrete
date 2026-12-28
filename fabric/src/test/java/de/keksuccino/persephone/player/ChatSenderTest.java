package de.keksuccino.persephone.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatSenderTest {

    @Test
    void charactersThatGetPlayersKickedGetRemoved() {
        assertEquals("aHello World", ChatSender.normalize("  \u00A7aHello\n\tWorld\u007F "));
        assertEquals("", ChatSender.normalize(" \n "));
    }

    @Test
    void onlyMessagesHaveALimit() {
        assertEquals("a".repeat(256), ChatSender.normalize("a".repeat(300)));
        assertEquals("/" + "a".repeat(300), ChatSender.normalize("/" + "a".repeat(300)));
    }

}
