package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;

/**
 * Everything a server tells about a file without downloading it.
 *
 * @param url The URL the file really has, after following all redirects.
 * @param size The size in bytes, or -1 if the server didn't tell it.
 * @param contentType {@link ContentType#UNKNOWN} if the server didn't tell it.
 * @param fileName Always a valid file name and never a path.
 * @param lastModified When the file changed the last time, or NULL if the server didn't tell it.
 * @param etag Identifies this version of the file, or NULL if the server doesn't support that.
 * @param resumable If the server says that it can send only a part of the file, so interrupted downloads can get continued.
 */
public record RemoteFileInfo(@NotNull URI url, long size, @NotNull ContentType contentType, @NotNull String fileName, @Nullable Instant lastModified, @Nullable String etag, boolean resumable) {

    /**
     * Asks the server about the file without downloading it. Blocks for up to 10 seconds, so never use this in the main thread.
     *
     * @throws WebStatusException If the server answers with an error. Only the status codes 404 and 410 mean that there is no such file. Others can mean that the server has a problem or doesn't
     * allow the request.
     * @throws IOException If there is no answer, for example because there is no internet connection.
     */
    @NotNull
    public static RemoteFileInfo fetch(@NotNull String url) throws IOException {
        return fetch(WebRequest.get(url).limits(WebLimits.CHECK));
    }

    /**
     * Asks the server about the file like {@link #fetch(String)}, but with all options of the request, like a login or {@link WebRequest#blockLocalAddresses()}. Its method and body don't matter.
     *
     * @param request Should have {@link WebLimits#CHECK} as limits, because this blocks for up to 5 minutes with the default ones.
     */
    @NotNull
    public static RemoteFileInfo fetch(@NotNull WebRequest request) throws IOException {
        // Both requests together must not take longer than one of them is allowed to
        WebOperation operation = new WebOperation(request.limits.overallTimeout(), request.progress);
        try (WebResponse response = createRequest(request, WebMethod.HEAD, operation).retry(WebRetry.NONE).send()) {
            if (response.isSuccessful() || (response.getStatusCode() == 404) || (response.getStatusCode() == 410)) return of(response.requireSuccess());
        } catch (IOException ex) {
            if (!WebFailures.isTemporary(ex)) throw ex;
        }
        // Some servers don't support asking for the headers only, so this starts a real download and stops it right after the headers
        try (WebResponse response = createRequest(request, WebMethod.GET, operation).send()) {
            return of(response.requireSuccess());
        }
    }

    @NotNull
    private static WebRequest createRequest(@NotNull WebRequest request, @NotNull WebMethod method, @NotNull WebOperation operation) {
        WebRequest copy = request.copyFor(method);
        copy.operation = operation;
        copy.allowsCompression = false;
        return copy;
    }

    @NotNull
    static RemoteFileInfo of(@NotNull WebResponse response) {
        boolean resumable = "bytes".equalsIgnoreCase(response.getHeader("Accept-Ranges"));
        return new RemoteFileInfo(response.getUrl(), response.getSize(), response.getContentType(), response.getFileName(), response.getLastModified(), response.getHeader("ETag"), resumable);
    }

}
