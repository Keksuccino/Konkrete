package de.keksuccino.persephone.file;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Thrown when a {@link PathProtection} forbids something. It is a {@link SecurityException}, like the ones for paths that lead out of the allowed directories, so code that doesn't care about
 * the difference can handle both together.
 */
public final class ProtectedPathException extends SecurityException {

    private final Reason reason;
    private final String userPath;

    ProtectedPathException(@NotNull Reason reason, @NotNull String userPath) {
        super(reason.logMessage + ": " + userPath);
        this.reason = reason;
        this.userPath = userPath;
    }

    @NotNull
    public Reason getReason() {
        return this.reason;
    }

    /**
     * @return The path the way users write it, see {@link UserPathResolver#toUserPath(java.nio.file.Path)}.
     */
    @NotNull
    public String getUserPath() {
        return this.userPath;
    }

    public enum Reason {

        /** It's in something with {@link PathProtection.Access#NONE}. */
        NO_ACCESS("no_access", "The path is off limits"),
        /** It's in something with {@link PathProtection.Access#READ_ONLY}. */
        READ_ONLY("read_only", "The path can only get read"),
        /** It's in something with {@link PathProtection.Access#RENAME_ONLY}, or that directory itself. */
        RENAME_ONLY("rename_only", "Nothing can get added to or removed from this directory"),
        /** The directory has something protected in it, like the game directory itself. */
        CONTAINS_PROTECTED("contains_protected", "The directory has protected files in it"),
        /** The file or directory has the name of a program or script, or an executable file would get new content. */
        PROGRAM("program", "The path would become a program or script"),
        /** {@link FileOpener} opened it a few seconds ago, and the system may still be busy with that. */
        RECENTLY_OPENED("recently_opened", "The path got opened a few seconds ago and can't change yet");

        private final String key;
        private final String logMessage;

        Reason(@NotNull String key, @NotNull String logMessage) {
            this.key = key;
            this.logMessage = logMessage;
        }

        /**
         * @return A text that explains the reason to players.
         */
        @NotNull
        public Component getDescription() {
            return Component.translatable("persephone.protected_path." + this.key);
        }

    }

}
