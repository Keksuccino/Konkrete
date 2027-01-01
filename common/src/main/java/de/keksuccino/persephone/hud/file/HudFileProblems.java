package de.keksuccino.persephone.hud.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Collects everything that is wrong in a HUD file, so the developer sees all of it at once in the log.
 */
final class HudFileProblems {

    private final List<String> problems = new ArrayList<>();
    @Nullable
    private String unusableReason;

    /**
     * @param path where it is in the file, like {@code parts.clock.drawn_by}
     */
    void add(@NotNull String path, @NotNull String problem) {
        this.problems.add(path + ": " + problem);
    }

    /**
     * Says that nothing in the file works.
     */
    void setUnusable(@NotNull String reason) {
        this.unusableReason = reason;
    }

    @NotNull
    List<String> getAll() {
        return this.problems;
    }

    /**
     * Returns the whole message for the log, or NULL if everything is fine.
     */
    @Nullable
    String createMessage(@NotNull String modId, @NotNull String location) {
        if (this.unusableReason != null) return "Can't use the HUD file of '" + modId + "' (" + location + "), so its parts only get found automatically. " + this.unusableReason;
        if (this.problems.isEmpty()) return null;
        return "The HUD file of '" + modId + "' (" + location + ") has problems. Everything else in it still works:\n  - " + String.join("\n  - ", this.problems);
    }

}
