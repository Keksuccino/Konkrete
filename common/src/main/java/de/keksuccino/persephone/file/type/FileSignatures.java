package de.keksuccino.persephone.file.type;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * The signatures of {@link FileTypes}. Every format only matches its own files, also if multiple formats share the same container. The only exceptions are formats that really are
 * the same, like JAR and ZIP files.
 */
final class FileSignatures {

    private static final FileSignature PNG_CONTAINER = FileSignature.bytes(0, 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n');
    private static final FileSignature RIFF_CONTAINER = FileSignature.text(0, "RIFF");
    private static final FileSignature OGG_CONTAINER = FileSignature.text(0, "OggS");
    private static final FileSignature MP4_CONTAINER = FileSignature.text(4, "ftyp");

    static final FileSignature APNG = PNG_CONTAINER.and(FileSignatures::hasPngAnimation);
    static final FileSignature PNG = PNG_CONTAINER.andNot(FileSignatures::hasPngAnimation);
    static final FileSignature JPEG = FileSignature.bytes(0, 0xFF, 0xD8, 0xFF);
    static final FileSignature GIF = FileSignature.text(0, "GIF87a").or(FileSignature.text(0, "GIF89a"));
    static final FileSignature WEBP = RIFF_CONTAINER.and(FileSignature.text(8, "WEBP"));
    /** The two letters at the start are not enough, because text can start with them as well. The four reserved bytes are always 0. */
    static final FileSignature BMP = FileSignature.text(0, "BM").and(FileSignature.bytes(6, 0, 0, 0, 0));
    static final FileSignature ICO = FileSignature.bytes(0, 0, 0, 1, 0);
    static final FileSignature ICNS = FileSignature.text(0, "icns");

    static final FileSignature OPUS = OGG_CONTAINER.and(FileSignature.text(28, "OpusHead"));
    static final FileSignature OGV = OGG_CONTAINER.and(FileSignature.text(29, "theora"));
    static final FileSignature OGG = OGG_CONTAINER.andNot(OPUS).andNot(OGV);
    static final FileSignature WAV = RIFF_CONTAINER.and(FileSignature.text(8, "WAVE"));
    static final FileSignature MP3 = FileSignature.text(0, "ID3").or(FileSignatures::hasMp3Frame);
    static final FileSignature FLAC = FileSignature.text(0, "fLaC");
    static final FileSignature M4A = MP4_CONTAINER.and(FileSignature.text(8, "M4A").or(FileSignature.text(8, "M4B")));

    static final FileSignature WEBM = start -> hasMatroskaType(start, "webm");
    static final FileSignature MKV = start -> hasMatroskaType(start, "matroska");
    static final FileSignature MOV = MP4_CONTAINER.and(FileSignature.text(8, "qt"));
    static final FileSignature AVI = RIFF_CONTAINER.and(FileSignature.text(8, "AVI "));
    /** AVIF and HEIC images use the same container as videos. */
    private static final FileSignature MP4_IMAGE = FileSignature.text(8, "avi").or(FileSignature.text(8, "he")).or(FileSignature.text(8, "mif")).or(FileSignature.text(8, "msf"));
    static final FileSignature MP4 = MP4_CONTAINER.andNot(M4A).andNot(MOV).andNot(MP4_IMAGE);

    /** ZIP files without anything in them have the second one. */
    static final FileSignature ZIP = FileSignature.bytes(0, 'P', 'K', 3, 4).or(FileSignature.bytes(0, 'P', 'K', 5, 6));
    static final FileSignature TTF = FileSignature.bytes(0, 0, 1, 0, 0, 0).or(FileSignature.text(0, "true"));
    static final FileSignature OTF = FileSignature.text(0, "OTTO");

    private FileSignatures() {
    }

    /**
     * Animated PNGs have an "acTL" chunk somewhere before the first chunk with pixels.
     */
    private static boolean hasPngAnimation(byte @NotNull [] start) {
        ByteBuffer buffer = ByteBuffer.wrap(start);
        long position = 8L;
        while ((position + 8L) <= start.length) {
            int type = buffer.getInt((int) position + 4);
            if (type == 0x6163544C) return true; // acTL
            if (type == 0x49444154) return false; // IDAT
            // Every chunk has its length and type before the data, and a checksum after it
            position += 12L + Integer.toUnsignedLong(buffer.getInt((int) position));
        }
        return false;
    }

    /**
     * MP3 files without tags directly start with the header of the first frame. Its first 11 bits are always 1. Checks everything else that can be invalid as well, because that's not much.
     */
    private static boolean hasMp3Frame(byte @NotNull [] start) {
        if ((start.length < 4) || ((start[0] & 0xFF) != 0xFF) || ((start[1] & 0xE0) != 0xE0)) return false;
        boolean knownVersion = (start[1] & 0x18) != 0x08;
        boolean layer3 = (start[1] & 0x06) == 0x02;
        boolean knownBitrate = (start[2] & 0xF0) != 0xF0;
        boolean knownSampleRate = (start[2] & 0x0C) != 0x0C;
        return knownVersion && layer3 && knownBitrate && knownSampleRate;
    }

    /**
     * WebM and MKV files only differ in the name in their header. It comes after the ID of its element (0x4282) and a byte with its length.
     */
    private static boolean hasMatroskaType(byte @NotNull [] start, @NotNull String type) {
        if ((start.length < 4) || (ByteBuffer.wrap(start).getInt(0) != 0x1A45DFA3)) return false;
        int end = Math.min(start.length, 256) - 3;
        for (int i = 4; i < end; i++) {
            if (((start[i] & 0xFF) == 0x42) && ((start[i + 1] & 0xFF) == 0x82)) return FileSignature.text(i + 3, type).matches(start);
        }
        return false;
    }

}
