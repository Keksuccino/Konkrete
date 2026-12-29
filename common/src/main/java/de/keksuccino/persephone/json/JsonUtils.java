package de.keksuccino.persephone.json;

import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.PathNotFoundException;
import de.keksuccino.persephone.file.FileUtils;
import de.keksuccino.persephone.web.WebUrls;
import de.keksuccino.persephone.web.WebUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reads values out of JSON with JSONPath, like {@code $.mods[0].id}.
 */
public class JsonUtils {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final int MAX_ZEROS = 20;

    /**
     * Returns everything that a JSONPath finds in a JSON text. Reads the whole text again with every call, so don't call this in every frame.
     *
     * @param jsonParsingPath If the path can match multiple things, like {@code $.mods[*].id}, every match is its own value. Otherwise, there is only one value, even if the path leads to an array. To
     *                        get the elements of an array instead, put {@code [*]} behind the path.
     * @return A mutable list with all values as text. Objects and arrays stay JSON, and a JSON {@code null} becomes the text {@code "null"}. Empty if there is nothing at the path, or if the JSON or
     *         the path can't get read, which only gets logged. <b>Broken JSON isn't always empty</b>, because a lot of it still gets read. For example, a missing bracket at the end doesn't matter, and
     *         with the path {@code $}, text that isn't JSON at all comes back as it is.
     */
    public static List<String> getJsonValueByPath(String jsonString, String jsonParsingPath) {
        List<String> values = new ArrayList<>();
        try {
            JsonPath path = JsonPath.compile(jsonParsingPath);
            Object result = path.read(jsonString);
            if (!path.isDefinite() && (result instanceof List<?> list)) {
                list.forEach(element -> values.add(toText(element)));
            } else {
                values.add(toText(result));
            }
        } catch (PathNotFoundException ex) {
            LOGGER.debug("[PERSEPHONE] There is nothing at this JSON path: {}", jsonParsingPath);
        } catch (Exception ex) {
            LOGGER.error("[PERSEPHONE] Failed to read JSON with the path: {}", jsonParsingPath, ex);
        }
        return values;
    }

    /**
     * Returns everything that a JSONPath finds in a JSON file. Reads the whole file again with every call, so don't call this in every frame.
     *
     * @param jsonParsingPath See {@link #getJsonValueByPath(String, String)}.
     * @return A mutable list with all values as text, where a JSON {@code null} is the text {@code "null"}. Empty if there is nothing at the path, or if the file is missing, empty or can't get
     *         read. Errors only get logged. Broken JSON isn't always empty, see {@link #getJsonValueByPath(String, String)}.
     */
    public static List<String> getJsonValueByPath(File jsonFile, String jsonParsingPath) {
        if ((jsonFile != null) && jsonFile.isFile()) {
            String json = FileUtils.readTextOrDefault(jsonFile.toPath(), "");
            if (!json.isBlank()) return getJsonValueByPath(json, jsonParsingPath);
        }
        return new ArrayList<>();
    }

    /**
     * Loads JSON from the web and returns everything that a JSONPath finds in it. <b>Blocks until the server answered</b>, so never use this in the main thread. A
     * {@link de.keksuccino.persephone.threading.BackgroundTask} is the right place for it.
     *
     * @param jsonParsingPath See {@link #getJsonValueByPath(String, String)}.
     * @return A mutable list with all values as text, where a JSON {@code null} is the text {@code "null"}. Empty if there is nothing at the path, or if loading it failed. Errors only get logged.
     *         An answer that isn't valid JSON, like an error page, isn't always empty, see {@link #getJsonValueByPath(String, String)}.
     */
    public static List<String> getJsonValueByPath(URI jsonUrl, String jsonParsingPath) {
        if (jsonUrl != null) {
            try {
                return getJsonValueByPath(WebUtils.readText(jsonUrl.toString()), jsonParsingPath);
            } catch (IOException ex) {
                if (!WebUtils.isStopped(ex)) LOGGER.error("[PERSEPHONE] Failed to read JSON from: {}", WebUrls.hideSecrets(jsonUrl), ex);
            }
        }
        return new ArrayList<>();
    }

    /**
     * Objects and arrays stay JSON, everything else becomes plain text.
     */
    private static String toText(Object value) {
        if ((value instanceof Map<?, ?>) || (value instanceof List<?>)) return Configuration.defaultConfiguration().jsonProvider().toJson(value);
        String text = String.valueOf(value);
        if ((value instanceof Number) && (text.indexOf('E') >= 0)) {
            // Java writes numbers like 12345678.5 as 1.23456785E7. Extreme numbers have to stay that way, because writing out all of their zeros could fill the memory.
            BigDecimal number = new BigDecimal(text);
            if (Math.abs(number.scale()) <= MAX_ZEROS) return number.toPlainString();
        }
        return text;
    }

}
