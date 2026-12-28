package de.keksuccino.persephone.input;

import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.file.Path;
import java.util.List;

/**
 * Files and folders that got dropped onto the window. The position is the one where they got dropped.
 */
public final class FileDropInputEvent extends MouseInputEvent {

    private final List<Path> files;

    FileDropInputEvent(@Nullable Screen screen, double x, double y, @NotNull List<Path> files) {
        super(screen, x, y);
        this.files = List.copyOf(files);
    }

    /**
     * @return At least one file or folder. The list can't get changed.
     */
    @NotNull
    public List<Path> getFiles() {
        return this.files;
    }

}
