package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.text.FormattingCodes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;

/**
 * Replaces placeholders in values that aren't formatted text, like URLs and file paths, and is fast enough for every
 * frame. {@link PlaceholderParser#replacePlaceholders(String)} is the wrong method for them, because it converts
 * {@code &} formatting codes, so {@code &embed} in a URL would become {@code §embed}.
 *
 * <pre>{@code
 * private final RawValuePlaceholderResolver urlResolver = new RawValuePlaceholderResolver();
 *
 * // In every frame
 * String url = this.urlResolver.resolve(this.rawUrl);
 * }</pre>
 *
 * <p><b>Keep one instance for every value</b>, for example in a field next to it. An instance only remembers its last
 * value, so with a new one for every call, or a single one for many values, they get parsed completely every time,
 * which is slow.</p>
 *
 * <p>If a value only gets read once, {@link PlaceholderParser#replacePlaceholdersPreservingFormattingCodes(String)} is
 * enough.</p>
 *
 * <p>Works in every thread, and threads can share an instance.</p>
 *
 * <p>How it works: The parse that keeps {@code &} characters never uses cached results, so it's slow. That's why this
 * does the normal parse first, which is cached, and the slow one only if the result of the normal one changed. The only
 * change it can't notice is a placeholder that switches between a code with {@code &} and the same one with
 * {@code §}.</p>
 */
public final class RawValuePlaceholderResolver {

    @Nullable
    private volatile Resolution lastResolution;

    /**
     * Returns the value with all placeholders and variables replaced, and with its {@code &} characters as they are.
     * Call it again every time you need the value, because placeholders can return something new at any time.
     *
     * <p>The result isn't always a valid URL or path, so check it before you use it. Placeholders that can't get
     * replaced stay in it, and if the value is longer than {@link PlaceholderParser#MAX_TEXT_LENGTH}, it's an error
     * text.</p>
     */
    @NotNull
    public String resolve(@NotNull String rawValue) {
        return this.resolve(rawValue, LocalVariables.EMPTY);
    }

    /**
     * Like {@link #resolve(String)}, but the value can also use variables that only exist for it, see {@link LocalVariables}.
     */
    @NotNull
    public String resolve(@NotNull String rawValue, @NotNull LocalVariables variables) {
        Objects.requireNonNull(rawValue);
        String parsedValue = PlaceholderParser.replacePlaceholders(rawValue, variables, false);
        Resolution last = this.lastResolution;
        if ((last != null) && last.parsedValue().equals(parsedValue) && last.rawValue().equals(rawValue)) return last.resolvedValue();
        String resolvedValue = PlaceholderParser.replacePlaceholders(rawValue, variables, true);
        // The normal parse can be a bit older, because it's cached. Results from different moments must not get remembered as a pair, or the wrong one would come back every time the placeholders have the old value again.
        if (FormattingCodes.fromAmpersands(resolvedValue).equals(parsedValue)) this.lastResolution = new Resolution(rawValue, parsedValue, resolvedValue);
        return resolvedValue;
    }

    private record Resolution(@NotNull String rawValue, @NotNull String parsedValue, @NotNull String resolvedValue) {
    }

}
