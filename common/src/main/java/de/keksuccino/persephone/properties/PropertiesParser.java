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
 * <p>Made for lists of objects that players can create, edit or share, like waypoints or the elements of a layout, with one block for every object. The format only knows text. For types and default
 * values, give the objects a {@link Property} for every setting and let {@link PropertyHolder#serializeProperties(PropertyContainer)} fill the block. Nothing gets saved on its own. For options and
 * other single values, {@link de.keksuccino.persephone.config.JsonConfig} is the better choice, and it has an overview of all classes for saving something.</p>
 *
 * <p>The format has no nesting, no comments, and one line per property. Lines that make no sense get ignored. Values keep their spaces and line breaks, but all spaces in names and types get lost. It
 * has nothing to do with the {@code .properties} files of Java.</p>
 */
public final class PropertiesParser {

    private static final Logger LOGGER = LogManager.getLogger();

    private PropertiesParser() {
    }

    /**
     * Reads as much of the text as possible. <b>Use {@link #parseStrict(String)} for files that get written again later</b>, because everything that couldn't get read would be gone then.
     *
     * <p>If the closing bracket of a container is missing, the container still gets read if another one starts after it. If it's the last one, it's missing in the result, for example because the file
     * is cut off. Only a warning in the log tells about both.</p>
     *
     * @return NULL if the text has no type, which means that it's not in this format, or if a line only has an opening bracket without a name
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
     * Reads the text like {@link #parse(String)}, but returns NULL if brackets are missing or in the wrong place, instead of only a part of the content. For files that get written again later.
     *
     * <p>It still ignores lines that are no properties, like comments, and properties outside of a container. They are gone after writing the file again, and nothing tells about that.</p>
     *
     * @return NULL if the text is damaged, for example because the file is cut off, or if it isn't in this format. Nothing gets logged. Don't overwrite the file then, or keep a copy of it with
     *         {@link de.keksuccino.persephone.file.FileBackups#createBackup(Path)} first.
     */
    @Nullable
    public static PropertyContainerSet parseStrict(@NotNull String text) {
        PropertiesReader reader = new PropertiesReader(text);
        PropertyContainerSet set = reader.read();
        return reader.isDamaged() ? null : set;
    }

    /**
     * Reads a property file with {@link #parse(String)}, so it also returns the readable part of a damaged file. <b>For files that get written again later</b>, use
     * {@code PropertiesParser.parseStrict(FileUtils.readText(file))} instead, or the other part is gone after that.
     *
     * @return NULL if the content isn't in this format
     * @throws IOException If the file doesn't exist or can't get read completely.
     */
    @Nullable
    public static PropertyContainerSet read(@NotNull Path file) throws IOException {
        PropertyContainerSet set = parse(FileUtils.readText(file));
        if (set == null) LOGGER.error("[PERSEPHONE] This is not a valid property file: {}", file);
        return set;
    }

    /**
     * Reads everything that is left in the stream with {@link #parse(String)}, so it also returns the readable part of damaged content. The caller has to close the stream.
     *
     * @return NULL if the content isn't in this format
     */
    @Nullable
    public static PropertyContainerSet read(@NotNull InputStream in) throws IOException {
        return parse(FileUtils.readText(in));
    }

    /**
     * Replaces the whole content of the file with the set, or creates the file and missing directories. If something goes wrong, the file keeps its old content.
     */
    public static void write(@NotNull Path file, @NotNull PropertyContainerSet set) throws IOException {
        FileUtils.writeText(file, serialize(set));
    }

    /**
     * Turns the set into the text of a property file, which {@link #parseStrict(String)} can read again. To save it directly, use {@link #write(Path, PropertyContainerSet)}.
     */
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
