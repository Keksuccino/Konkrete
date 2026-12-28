package de.keksuccino.persephone.system;

import org.jetbrains.annotations.NotNull;
import java.util.Locale;

/**
 * The operating system the game or server runs on.
 *
 * <pre>{@code
 * if (OperatingSystem.isWindows()) loadWindowsLibrary();
 * }</pre>
 */
public enum OperatingSystem {

    WINDOWS,
    MACOS,
    /** All distributions, and also Android, where the game only runs with special launchers. */
    LINUX,
    /** Something rare like FreeBSD. */
    OTHER;

    private static final OperatingSystem CURRENT = detect(System.getProperty("os.name", ""));

    @NotNull
    public static OperatingSystem current() {
        return CURRENT;
    }

    public static boolean isWindows() {
        return CURRENT == WINDOWS;
    }

    public static boolean isMacOS() {
        return CURRENT == MACOS;
    }

    public static boolean isLinux() {
        return CURRENT == LINUX;
    }

    /**
     * @return What the system calls itself, like {@code Windows 11}, {@code Mac OS X} or {@code Linux}.
     */
    @NotNull
    public static String getSystemName() {
        return System.getProperty("os.name", "");
    }

    /**
     * @return The version of the system, like {@code 26.1}. This is the one of the kernel on Linux, and an internal one on Windows, like {@code 10.0} for Windows 11.
     */
    @NotNull
    public static String getSystemVersion() {
        return System.getProperty("os.version", "");
    }

    /**
     * @return The CPU architecture that Java was made for, like {@code amd64} or {@code aarch64}. The CPU itself can be a different one if the system emulates it.
     */
    @NotNull
    public static String getArchitecture() {
        return System.getProperty("os.arch", "");
    }

    @NotNull
    static OperatingSystem detect(@NotNull String name) {
        String lowerCaseName = name.toLowerCase(Locale.ROOT);
        // "Darwin" contains "win", so searching for that everywhere in the name would be wrong
        if (lowerCaseName.startsWith("windows")) return WINDOWS;
        if (lowerCaseName.startsWith("mac") || lowerCaseName.startsWith("darwin")) return MACOS;
        return lowerCaseName.contains("linux") ? LINUX : OTHER;
    }

}
