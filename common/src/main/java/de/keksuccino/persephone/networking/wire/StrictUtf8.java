package de.keksuccino.persephone.networking.wire;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * UTF-8 that never replaces broken text with question marks, but fails instead.
 */
final class StrictUtf8 {

    static final int TOO_LONG = -1;

    private StrictUtf8() {
    }

    /**
     * @return How many bytes the text needs, or {@link #TOO_LONG} if there are more than {@code maxBytes}.
     * @throws CharacterCodingException If the text has only one half of an emoji or similar character.
     */
    static int countBytes(@NotNull String text, int maxBytes) throws CharacterCodingException {
        int bytes = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x80) {
                bytes++;
            } else if (c < 0x800) {
                bytes += 2;
            } else if (!Character.isSurrogate(c)) {
                bytes += 3;
            } else {
                if (!Character.isHighSurrogate(c) || ((i + 1) >= text.length()) || !Character.isLowSurrogate(text.charAt(i + 1))) throw new CharacterCodingException();
                bytes += 4;
                i++;
            }
            if (bytes > maxBytes) return TOO_LONG;
        }
        return bytes;
    }

    /**
     * @throws CharacterCodingException If the bytes aren't valid UTF-8.
     */
    @NotNull
    static String decode(byte @NotNull [] bytes) throws CharacterCodingException {
        // Java is a lot faster in converting text this way than with a strict decoder. It replaces everything that's broken with this character, so only texts with it need the strict check.
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.indexOf('\uFFFD') < 0) return text;
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
    }

    @NotNull
    static String read(@NotNull FriendlyByteBuf buffer, int maxBytes) throws CharacterCodingException {
        int length = buffer.readVarInt();
        if ((length < 0) || (length > maxBytes) || (length > buffer.readableBytes())) throw new DecoderException("The text has an invalid length: " + length);
        byte[] bytes = new byte[length];
        buffer.readBytes(bytes);
        return decode(bytes);
    }

}
