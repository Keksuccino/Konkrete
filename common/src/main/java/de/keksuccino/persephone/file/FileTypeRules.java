package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Tells which file types are safe to open with the default program of the system, and which ones can run code.
 *
 * <p>Opening uses an allowlist, because the default program of countless file types runs code (shortcuts, scripts, installers, app
 * bundles, documents with macros and so on). Every allowed type opens in a viewer, player or text editor by default. Files written by
 * mods also lack the "downloaded from the internet" mark of the operating system, so the system would not warn the user before running them.</p>
 *
 * <p>{@link #isProgramName(String)} is a blocklist for features that let users or downloaded content create files. It keeps them from
 * leaving programs behind that the user could start by accident. A blocklist can never be complete, so never use it to decide if
 * something is safe to open.</p>
 */
public final class FileTypeRules {

    private static final Set<String> OPENABLE_EXTENSIONS = Set.of(
            // Images
            "png", "apng", "jpg", "jpeg", "jpe", "jfif", "gif", "bmp", "webp", "tif", "tiff", "ico", "avif", "heic", "heif", "tga",
            // Audio
            "mp3", "ogg", "oga", "opus", "wav", "flac", "m4a", "aac", "aif", "aiff", "mid", "midi",
            // Video
            "mp4", "m4v", "webm", "mkv", "mov", "avi", "ogv", "mpg", "mpeg",
            // Text and config files
            "txt", "log", "json", "json5", "jsonc", "md", "toml", "yml", "yaml", "properties", "cfg", "conf", "ini", "mcmeta", "lang", "snbt", "mcfunction", "fsh", "vsh", "glsl"
    );

    private static final Set<String> PROGRAM_EXTENSIONS = Set.of(
            // Windows programs, installers and libraries
            "exe", "com", "scr", "pif", "cpl", "msc", "msi", "msp", "mst", "msix", "msixbundle", "appx", "appxbundle", "appinstaller",
            "application", "appref-ms", "gadget", "xbap", "dll", "ocx", "sys", "drv", "diagcab", "diagcfg", "diagpkg",
            // Windows scripts
            "bat", "cmd", "ps1", "psm1", "psd1", "ps1xml", "psc1", "pssc", "cdxml", "msh", "msh1", "msh2", "mshxml", "msh1xml", "msh2xml",
            "vb", "vbs", "vbe", "js", "jse", "mjs", "cjs", "ws", "wsf", "wsc", "wsh", "sct", "hta", "chm", "hlp", "reg", "inf", "ins", "isp",
            "its", "ahk", "au3",
            // Windows shortcuts and shell files
            "lnk", "url", "website", "scf", "shb", "shs", "library-ms", "search-ms", "searchconnector-ms", "settingcontent-ms",
            // Office files that can contain macros
            "doc", "dot", "docm", "dotm", "xls", "xlt", "xlsm", "xltm", "xlsb", "xlam", "xla", "xll", "ppt", "pot", "pps", "pptm", "potm",
            "ppam", "ppsm", "sldm", "mdb", "mde", "accdb", "accde", "ade", "adp", "iqy", "slk",
            // Java
            "jar", "class", "jnlp",
            // Native libraries of other systems
            "so", "dylib", "jnilib",
            // macOS apps, scripts, installers and shortcuts
            "app", "command", "tool", "terminal", "workflow", "action", "scpt", "scptd", "applescript", "osax", "pkg", "mpkg", "dmg",
            "webloc", "inetloc", "fileloc", "kext", "prefpane", "plugin", "bundle", "framework", "saver", "qlgenerator", "mdimporter", "xpc", "appex",
            // Linux scripts, launchers and packages
            "sh", "bash", "zsh", "csh", "tcsh", "ksh", "fish", "run", "desktop", "appimage", "deb", "rpm", "flatpak", "flatpakref", "snap",
            // Other script languages
            "py", "pyw", "pyc", "pyo", "pyz", "pyzw", "rb", "rbw", "pl", "pm", "php", "phar", "lua", "tcl", "groovy", "gvy", "jsh"
    );

    /** Versioned native libraries of Linux, like "libexample.so.1". */
    private static final Pattern VERSIONED_NATIVE_LIBRARY = Pattern.compile(".*\\.so(\\.[0-9]+)+");
    /** Characters the file systems of macOS ignore in names, so they could hide inside a protected name. */
    private static final Pattern IGNORED_NAME_CHARACTERS = Pattern.compile("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]");

    private FileTypeRules() {
    }

    /**
     * Checks if a file can get opened with the default program of the system without starting a program. {@link FileOpener} does that on
     * its own.
     *
     * <p>Only knows common images, audio, videos and simple text files. Everything else counts as not openable, also harmless types like
     * PDF, HTML, SVG and ZIP, and files without an extension.</p>
     *
     * @param fileName The name of the real file, with all links resolved. A link with the name {@code image.png} can lead to a program.
     */
    public static boolean isOpenableFileName(@NotNull String fileName) {
        return OPENABLE_EXTENSIONS.contains(getNormalizedExtension(normalizeName(fileName)));
    }

    /**
     * Checks if a directory can be opened in the file manager of the system without starting a program.
     * macOS starts app bundles instead of showing them, and every bundle has an Info.plist in its Contents directory.
     * Windows treats directories whose names end with a class ID in curly brackets as shell objects instead of normal directories.
     *
     * @param realDirectory The real path of the directory, with all links resolved.
     */
    public static boolean isOpenableDirectory(@NotNull Path realDirectory) {
        Path fileName = realDirectory.getFileName();
        if (fileName != null) {
            String normalizedName = normalizeName(fileName.toString());
            if (isNormalizedProgramName(normalizedName)) return false;
            if (normalizedName.endsWith("}") && normalizedName.contains("{")) return false;
        }
        return !Files.exists(realDirectory.resolve("Contents").resolve("Info.plist"), LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Checks if a file or directory with this name can run code, like programs, scripts, app bundles or libraries. Made for keeping users
     * and downloaded content from creating such files.
     *
     * <p><b>FALSE doesn't mean that a file is safe to open</b>, because this is only a list of known extensions, which can never be
     * complete. Use {@link #isOpenableFileName(String)} for that.</p>
     *
     * @param fileName A single name. Of a path, only the last part counts, so check the names of its directories separately.
     */
    public static boolean isProgramName(@NotNull String fileName) {
        return isNormalizedProgramName(normalizeName(fileName));
    }

    private static boolean isNormalizedProgramName(@NotNull String normalizedName) {
        return PROGRAM_EXTENSIONS.contains(getNormalizedExtension(normalizedName)) || VERSIONED_NATIVE_LIBRARY.matcher(normalizedName).matches();
    }

    /**
     * Normalizes a file name the way file systems compare names, so other spellings can't get around a list of forbidden names. Windows and
     * macOS ignore the case of names, macOS ignores some invisible characters, and Windows ignores dots and spaces at the end of names.
     * Converting to upper case before lower case also folds letters like the long s (ſ) and the dotless i (ı), which the file systems treat
     * as s and i.
     *
     * @return Only made for comparing it with other normalized names, not for creating files.
     */
    @NotNull
    public static String normalizeName(@NotNull String fileName) {
        String visibleName = IGNORED_NAME_CHARACTERS.matcher(fileName).replaceAll("");
        return PathUtils.stripTrailingDotsAndSpaces(visibleName).toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
    }

    /**
     * Unlike {@link PathUtils#getExtension(String)}, this also sees the extension of names that only consist of one (".exe"), because the
     * system picks the program by it.
     */
    @NotNull
    private static String getNormalizedExtension(@NotNull String normalizedName) {
        int dot = normalizedName.lastIndexOf('.');
        return (dot >= 0) ? normalizedName.substring(dot + 1) : "";
    }

}
