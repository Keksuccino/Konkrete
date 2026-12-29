package de.keksuccino.persephone.properties;

import de.keksuccino.persephone.file.FileUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

/**
 * Reads and writes property files, a simple text format that is easy to edit by hand:
 *
 * <pre>
 * type = my_waypoints
 *
 * waypoint {
 *   name = My Base
 *   color = #FF8800
 * }
 * </pre>
 *
 * <pre>{@code
 * PropertyContainer waypoint = new PropertyContainer("waypoint");
 * waypoint.putProperty("name", "My Base");
 * PropertyContainerSet waypoints = new PropertyContainerSet("my_waypoints");
 * waypoints.putContainer(waypoint);
 * PropertiesParser.write(file, waypoints);
 * }</pre>
 *
 * <p>The format has no nesting, no comments, and one line per property. Lines that make no sense get ignored. Values keep their spaces and line breaks, but all spaces in names and types get lost.</p>
 */
public final class PropertiesParser {

    private static final Logger LOGGER = LogManager.getLogger();

    private PropertiesParser() {
    }

    /**
     * Reads as much as possible: a container without its closing bracket still counts if another one starts after it, but gets left out at the end of the text.
     * Use {@link #parseStrict(String)} for files that get written again later, because everything that couldn't get read would be gone then.
     *
     * @return NULL if the text has no type, which means that it's not in this format
     */
    @Nullable
    public static PropertyContainerSet parse(@NotNull String text) {
        PropertiesReader reader = new PropertiesReader(text);
        PropertyContainerSet set = reader.read();
        if (set == null) {
            LOGGER.error("[PERSEPHONE] Failed to read a text with properties, because it has no type or a container without a name!");
        } else if (reader.isDamaged()) {
            LOGGER.warn("[PERSEPHONE] A text with properties of the type '{}' has missing or misplaced brackets, so some of its content can be wrong or missing!", set.getType());
        }
        return set;
    }

    /**
     * @return NULL if the text isn't in this format, or if something is missing, for example because the file is cut off
     */
    @Nullable
    public static PropertyContainerSet parseStrict(@NotNull String text) {
        PropertiesReader reader = new PropertiesReader(text);
        PropertyContainerSet set = reader.read();
        return reader.isDamaged() ? null : set;
    }

    /**
     * @return NULL if the content isn't in this format, see {@link #parse(String)}
     * @throws IOException If the file doesn't exist or can't get read completely.
     */
    @Nullable
    public static PropertyContainerSet read(@NotNull Path file) throws IOException {
        PropertyContainerSet set = parse(FileUtils.readText(file));
        if (set == null) LOGGER.error("[PERSEPHONE] This is not a valid property file: {}", file);
        return set;
    }

    /**
     * Reads everything that is left in the stream. The caller has to close the stream.
     *
     * @see #read(Path)
     */
    @Nullable
    public static PropertyContainerSet read(@NotNull InputStream in) throws IOException {
        return parse(FileUtils.readText(in));
    }

    /**
     * Creates missing directories. If something goes wrong, the file keeps its old content.
     */
    public static void write(@NotNull Path file, @NotNull PropertyContainerSet set) throws IOException {
        FileUtils.writeText(file, serialize(set));
    }

    @NotNull
    public static String serialize(@NotNull PropertyContainerSet set) {
        StringBuilder text = new StringBuilder(1024);
        text.append("type = ").append(set.getType()).append("\n\n");
        for (PropertyContainer container : set.getContainers()) {
            text.append(container.getType()).append(" {\n");
            container.getProperties().forEach((name, value) -> {
                text.append("  ").append(name).append(" = ");
                PropertyValueFormat.write(text, value);
                text.append('\n');
            });
            text.append("}\n\n");
        }
        return text.toString();
    }

}
