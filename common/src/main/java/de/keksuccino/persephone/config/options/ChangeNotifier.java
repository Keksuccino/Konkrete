package de.keksuccino.persephone.config.options;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Runs the listeners of all options of a mod after the changes that caused them, one after another and in the order of the changes, no matter which threads they come from.
 *
 * <p>Running listeners while a change still happens would be wrong in two ways: The config is locked then, so a listener that waits for another thread could freeze the game.
 * And if a listener changes the option again, the listeners after it would get the newer value first and the outdated one last.</p>
 */
final class ChangeNotifier {

    private final Queue<Runnable> notifications = new ArrayDeque<>();
    private int runningChanges;
    private boolean notifying;

    /**
     * @param change Can contain other changes.
     */
    void runChange(@NotNull Runnable change) {
        synchronized (this) {
            this.runningChanges++;
        }
        try {
            change.run();
        } finally {
            this.finishChange();
        }
    }

    /**
     * Has to be called while a change runs.
     *
     * @param notification Must not throw exceptions.
     */
    synchronized void add(@NotNull Runnable notification) {
        this.notifications.add(notification);
    }

    private void finishChange() {
        synchronized (this) {
            this.runningChanges--;
            // The other change, or the one that already runs the listeners, takes care of the notifications of this one too
            if (this.runningChanges > 0 || this.notifying) return;
            this.notifying = true;
        }
        Runnable notification;
        while ((notification = this.pollOrStop()) != null) {
            notification.run();
        }
    }

    // Stopping has to happen in the same step as finding out that nothing is left, or a notification that gets added in between would have to wait for the next change
    private synchronized Runnable pollOrStop() {
        Runnable notification = this.notifications.poll();
        if (notification == null) this.notifying = false;
        return notification;
    }

}
