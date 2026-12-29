package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;

/**
 * Reads scripts in all versions of the format: SSA v4, ASS v4+, and the few additions of v4++. Nothing in a script causes an exception. What makes no sense gets skipped.
 */
public final class AssParser {

    private AssParser() {
    }

    /**
     * Reads a complete file.
     *
     * @param data The file in any encoding, see {@link TextDecoder}. The script keeps using this array, so nobody is allowed to change it afterwards.
     */
    @NotNull
    public static AssScript parse(byte @NotNull [] data) {
        AssScript script = new AssScript(TextDecoder.toUtf8(data));
        script.trim();
        return script;
    }

    /**
     * Reads the setup data of a subtitle track of a video file, which is the part of the script before the events. They follow with {@link AssScript#addPacket(byte[], int, int, long, long)}.
     *
     * @param codecPrivate Always UTF-8.
     */
    @NotNull
    public static AssScript parseHeader(byte @NotNull [] codecPrivate) {
        return new AssScript(codecPrivate);
    }

}
