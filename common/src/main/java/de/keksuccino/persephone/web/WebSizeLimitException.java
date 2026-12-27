package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.FileUtils;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.net.URI;

/**
 * Thrown when the answer of a server is bigger than {@link WebLimits#maxBytes()}.
 */
public final class WebSizeLimitException extends IOException {

    WebSizeLimitException(@NotNull URI url, long maxBytes) {
        super("The answer is bigger than the allowed " + FileUtils.formatSize(maxBytes) + ": " + WebUrls.hideSecrets(url));
    }

}
