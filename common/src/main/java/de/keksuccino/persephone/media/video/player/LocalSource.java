package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.FileByteSource;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

/**
 * A video in a local file.
 */
final class LocalSource extends ContainerSource {

    private final Path file;

    LocalSource(@NotNull Path file) {
        this.file = file;
    }

    @Override
    @NotNull
    protected ByteSource openBytes(@NotNull BooleanSupplier cancelled, boolean background) throws IOException {
        return new FileByteSource(this.file);
    }

}
