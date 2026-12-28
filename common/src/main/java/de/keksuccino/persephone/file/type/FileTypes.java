package de.keksuccino.persephone.file.type;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The most common file types. All of them are in the {@link FileTypeRegistry}.
 *
 * <p>This only means that Persephone knows the format, not that Minecraft or a mod can load it. {@link FileCodecs} tells which types can get loaded.</p>
 */
public final class FileTypes {

    private static final List<FileType> TYPES = new ArrayList<>();

    public static final FileType PNG = add(create("png", MediaKind.IMAGE, "png").mimeTypes("image/png").signature(FileSignatures.PNG));
    /** Animated PNGs also exist with {@code png} as extension. {@link FileTypeGroup#detect(java.nio.file.Path)} recognizes them. */
    public static final FileType APNG = add(create("apng", MediaKind.IMAGE, "apng").mimeTypes("image/apng", "image/vnd.mozilla.apng").signature(FileSignatures.APNG).animated().displayName(Component.translatable("persephone.file_type.apng")));
    public static final FileType JPEG = add(create("jpeg", MediaKind.IMAGE, "jpg", "jpeg", "jfif").mimeTypes("image/jpeg").signature(FileSignatures.JPEG));
    public static final FileType GIF = add(create("gif", MediaKind.IMAGE, "gif").mimeTypes("image/gif").signature(FileSignatures.GIF).animated());
    public static final FileType WEBP = add(create("webp", MediaKind.IMAGE, "webp").mimeTypes("image/webp").signature(FileSignatures.WEBP).animated());
    public static final FileType BMP = add(create("bmp", MediaKind.IMAGE, "bmp").mimeTypes("image/bmp", "image/x-ms-bmp").signature(FileSignatures.BMP));
    public static final FileType SVG = add(create("svg", MediaKind.IMAGE, "svg").mimeTypes("image/svg+xml"));
    public static final FileType ICO = add(create("ico", MediaKind.IMAGE, "ico").mimeTypes("image/x-icon", "image/vnd.microsoft.icon").signature(FileSignatures.ICO));
    /** The icons of apps on macOS. */
    public static final FileType ICNS = add(create("icns", MediaKind.IMAGE, "icns").mimeTypes("image/icns", "image/x-icns").signature(FileSignatures.ICNS).displayName(Component.translatable("persephone.file_type.icns")));

    public static final FileType OGG = add(create("ogg", MediaKind.AUDIO, "ogg", "oga").mimeTypes("audio/ogg", "audio/vorbis", "application/ogg").signature(FileSignatures.OGG));
    public static final FileType OPUS = add(create("opus", MediaKind.AUDIO, "opus").mimeTypes("audio/opus").signature(FileSignatures.OPUS));
    public static final FileType WAV = add(create("wav", MediaKind.AUDIO, "wav").mimeTypes("audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave").signature(FileSignatures.WAV));
    public static final FileType MP3 = add(create("mp3", MediaKind.AUDIO, "mp3").mimeTypes("audio/mpeg", "audio/mp3").signature(FileSignatures.MP3));
    public static final FileType FLAC = add(create("flac", MediaKind.AUDIO, "flac").mimeTypes("audio/flac", "audio/x-flac").signature(FileSignatures.FLAC));
    public static final FileType M4A = add(create("m4a", MediaKind.AUDIO, "m4a").mimeTypes("audio/mp4", "audio/x-m4a").signature(FileSignatures.M4A));

    public static final FileType MP4 = add(create("mp4", MediaKind.VIDEO, "mp4", "m4v").mimeTypes("video/mp4", "video/x-m4v").signature(FileSignatures.MP4));
    public static final FileType WEBM = add(create("webm", MediaKind.VIDEO, "webm").mimeTypes("video/webm").signature(FileSignatures.WEBM));
    public static final FileType MKV = add(create("mkv", MediaKind.VIDEO, "mkv").mimeTypes("video/x-matroska", "video/matroska").signature(FileSignatures.MKV));
    public static final FileType MOV = add(create("mov", MediaKind.VIDEO, "mov").mimeTypes("video/quicktime").signature(FileSignatures.MOV));
    public static final FileType AVI = add(create("avi", MediaKind.VIDEO, "avi").mimeTypes("video/x-msvideo", "video/vnd.avi").signature(FileSignatures.AVI));
    public static final FileType OGV = add(create("ogv", MediaKind.VIDEO, "ogv").mimeTypes("video/ogg").signature(FileSignatures.OGV));

    public static final FileType PLAIN_TEXT = add(create("plain_text", MediaKind.TEXT, "txt").mimeTypes("text/plain"));
    public static final FileType MARKDOWN = add(create("markdown", MediaKind.TEXT, "md", "markdown").mimeTypes("text/markdown", "text/x-markdown"));
    public static final FileType JSON = add(create("json", MediaKind.TEXT, "json").mimeTypes("application/json", "text/json"));
    /** JSON with comments and other additions. */
    public static final FileType JSON5 = add(create("json5", MediaKind.TEXT, "json5", "jsonc").mimeTypes("application/json5"));
    public static final FileType YAML = add(create("yaml", MediaKind.TEXT, "yml", "yaml").mimeTypes("application/yaml", "application/x-yaml", "text/yaml"));
    public static final FileType TOML = add(create("toml", MediaKind.TEXT, "toml").mimeTypes("application/toml"));
    public static final FileType XML = add(create("xml", MediaKind.TEXT, "xml").mimeTypes("application/xml", "text/xml"));
    public static final FileType HTML = add(create("html", MediaKind.TEXT, "html", "htm", "shtml").mimeTypes("text/html"));
    public static final FileType CSS = add(create("css", MediaKind.TEXT, "css").mimeTypes("text/css"));
    public static final FileType JAVASCRIPT = add(create("javascript", MediaKind.TEXT, "js").mimeTypes("text/javascript", "application/javascript", "application/x-javascript"));
    public static final FileType CSV = add(create("csv", MediaKind.TEXT, "csv").mimeTypes("text/csv"));
    public static final FileType PROPERTIES = add(create("properties", MediaKind.TEXT, "properties"));
    public static final FileType CONFIG = add(create("config", MediaKind.TEXT, "cfg", "conf", "ini"));
    public static final FileType LOG = add(create("log", MediaKind.TEXT, "log").mimeTypes("text/plain"));
    public static final FileType LANG = add(create("lang", MediaKind.TEXT, "lang"));
    public static final FileType MCMETA = add(create("mcmeta", MediaKind.TEXT, "mcmeta"));
    public static final FileType MCFUNCTION = add(create("mcfunction", MediaKind.TEXT, "mcfunction"));
    public static final FileType SNBT = add(create("snbt", MediaKind.TEXT, "snbt"));
    public static final FileType GLSL = add(create("glsl", MediaKind.TEXT, "glsl", "vsh", "fsh"));

    public static final FileType ZIP = add(create("zip", MediaKind.OTHER, "zip").mimeTypes("application/zip", "application/x-zip-compressed").signature(FileSignatures.ZIP));
    public static final FileType JAR = add(create("jar", MediaKind.OTHER, "jar").mimeTypes("application/java-archive").signature(FileSignatures.ZIP));
    public static final FileType TTF = add(create("ttf", MediaKind.OTHER, "ttf").mimeTypes("font/ttf", "font/sfnt").signature(FileSignatures.TTF));
    public static final FileType OTF = add(create("otf", MediaKind.OTHER, "otf").mimeTypes("font/otf").signature(FileSignatures.OTF));

    private FileTypes() {
    }

    @NotNull
    static List<FileType> getAll() {
        return Collections.unmodifiableList(TYPES);
    }

    @NotNull
    private static FileType.Builder create(@NotNull String name, @NotNull MediaKind kind, @NotNull String... extensions) {
        return FileType.builder(Identifier.fromNamespaceAndPath("persephone", name), kind).extensions(extensions);
    }

    @NotNull
    private static FileType add(@NotNull FileType.Builder builder) {
        FileType type = builder.build();
        TYPES.add(type);
        return type;
    }

}
