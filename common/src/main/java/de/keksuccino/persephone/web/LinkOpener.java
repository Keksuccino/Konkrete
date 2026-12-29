package de.keksuccino.persephone.web;

import com.mojang.blaze3d.Blaze3D;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.window.OffscreenTestClient;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Opens links in the browser or mail program of the user, but only web links and simple mail links. The system opens everything else with programs that could run code,
 * like links to local files. Only works on the client.
 */
public final class LinkOpener {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String MAIL_SCHEME = "mailto:";
    /** The fields of a mail link that only fill in the draft. Mail programs also know others, for example to attach local files. */
    private static final Set<String> SAFE_MAIL_FIELDS = Set.of("to", "cc", "bcc", "subject", "body");

    private static final Pattern FIELD_CHARACTERS = Pattern.compile("[?&;=]");

    private LinkOpener() {
    }

    /**
     * Opens a link in the browser or mail program of the user. Doesn't block.
     *
     * <p><b>The link opens right away, without asking the user.</b> So let the user confirm links that come from other players or servers first, for example with the
     * {@link net.minecraft.client.gui.screens.ConfirmLinkScreen} of Minecraft.</p>
     *
     * <p>Without an exception, the system got told to open the link. Nobody finds out if that worked, Minecraft only logs it if it didn't.</p>
     *
     * @throws UnsafeUrlException If this is no web link or simple mail link. {@link #parse(String)} checks that without opening it.
     * @throws IOException If this is a dedicated server.
     */
    public static void open(@NotNull String link) throws IOException {
        URI uri = parse(link);
        if (uri == null) throw new UnsafeUrlException("Only web links and simple mail links can get opened");
        if (!Services.PLATFORM.isOnClient()) throw new IOException("Links can only get opened on the client");
        // Test clients must never open anything on the screen of the user, see TESTING_GUIDELINES.md
        if (OffscreenTestClient.isEnabled()) {
            LOGGER.info("[PERSEPHONE] Off-screen test client mode: Skipped opening {}", WebUrls.hideSecrets(uri));
            return;
        }
        Blaze3D.openUri(uri);
    }

    /**
     * Opens a link like {@link #open(String)}, but logs failures instead of throwing them. Also doesn't ask the user first.
     *
     * @return If the system got told to open the link.
     */
    public static boolean openQuietly(@NotNull String link) {
        try {
            open(link);
            return true;
        } catch (IOException ex) {
            LOGGER.error("[PERSEPHONE] Failed to open link: {}", WebUrls.hideSecrets(link), ex);
            return false;
        }
    }

    /**
     * Checks a link without opening it, for example before showing it. Fixes small mistakes in it, like {@link WebUrls#parse(String)} does.
     *
     * @return The link the way {@link #open(String)} opens it, or NULL if it isn't allowed.
     */
    @Nullable
    public static URI parse(@Nullable String link) {
        if (link == null) return null;
        String text = link.strip();
        return text.regionMatches(true, 0, MAIL_SCHEME, 0, MAIL_SCHEME.length()) ? parseMailLink(text.substring(MAIL_SCHEME.length())) : WebUrls.parse(text);
    }

    @Nullable
    private static URI parseMailLink(@NotNull String addressAndFields) {
        int fieldsStart = addressAndFields.indexOf('?');
        String address = (fieldsStart >= 0) ? addressAndFields.substring(0, fieldsStart) : addressAndFields;
        String fields = (fieldsStart >= 0) ? addressAndFields.substring(fieldsStart + 1) : "";
        // Some mail programs also split fields at semicolons, or don't care about where the fields start. So another field could hide behind the address or the value of an allowed field.
        if ((fields.indexOf(';') >= 0) || FIELD_CHARACTERS.matcher(WebUrls.decode(address)).find()) return null;
        for (String field : WebUrls.splitQuery(fields)) {
            // The names can be escaped as well, like "%61ttach" for "attach"
            if (!field.isEmpty() && !SAFE_MAIL_FIELDS.contains(WebUrls.decode(field.split("=", 2)[0]).toLowerCase(Locale.ROOT))) return null;
        }
        try {
            return new URI(MAIL_SCHEME + WebUrls.escapeQuery(address) + ((fieldsStart >= 0) ? ("?" + WebUrls.escapeQuery(fields)) : ""));
        } catch (URISyntaxException ex) {
            return null;
        }
    }

}
