package de.keksuccino.persephone.properties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

class PropertiesParserTest {

    private static final String LINE_BREAK = "%%!serialized_property_newline!%%";
    /** The parts random texts get built from: everything that has a meaning in the format, all kinds of spaces, and characters that only look like spaces. */
    private static final String[] PARTS = {"type", "t y p e", "a", "key", "=", "=", " = ", "{", "{", "}", "}", " ", "\t", "\u000B", "\f", "\u00A0", "\u2003", "\u2028", "\u3000", "\u200C", "\u0085", "\u001C", "\uFEFF",
            "\n", "\n", "\n", "\r", "\r\n", " {\n", "}\n", "type = x\n", "box {\n", LINE_BREAK, "{\"placeholder\":\"x\"}", "😀"};

    @Test
    void writesTheExactFormatOfExistingFiles() {
        PropertyContainer first = new PropertyContainer("element");
        first.putProperty("text", "a = {b} ");
        first.putProperty("lines", "1\r\n2\r3\n");
        first.putProperty("empty", "");
        PropertyContainerSet set = set("layout", first, new PropertyContainer("empty_box"));

        assertEquals("type = layout\n\nelement {\n  text = a = {b} \n  lines = 1" + LINE_BREAK + "2" + LINE_BREAK + "3" + LINE_BREAK + "\n  empty = \n}\n\nempty_box {\n}\n\n", PropertiesParser.serialize(set));
        assertEquals("type = layout\n\n", PropertiesParser.serialize(new PropertyContainerSet("layout")));
    }

    @Test
    void readsHandwrittenFiles() {
        PropertyContainerSet set = PropertiesParser.parse("""
                 t y p e\t=\u00A0my layout\u3000

                some text without meaning
                ignored = outside of a container
                el em ent{
                no_space=a
                  two spaces =  b\s
                equation = 1 + 1 = 2
                json = {"placeholder":"x"}
                json = {"placeholder":"y"}
                = no name
                type = inside
                } the rest of this line gets ignored = yes
                element {
                }
                """.replace("\n", "\r\n"));

        assertEquals("mylayout[element{no_space=a, twospaces= b , equation=1 + 1 = 2, json={\"placeholder\":\"y\"}, =no name, type=inside}, element{}]", String.valueOf(set));
    }

    @Test
    void readsAsMuchAsPossibleOfBrokenFiles() {
        assertEquals("x[a{b=1}, c{d=2}]", String.valueOf(PropertiesParser.parse("type = x\na {\n b = 1\nc {\n d = 2\n}\n")), "missing bracket between two containers");
        assertEquals("x[a{b=1}]", String.valueOf(PropertiesParser.parse("type = x\na {\n b = 1\n}\nc {\n d = 2\n")), "missing bracket at the end");
        assertEquals("x[a{b=1}, e={d=2}]", String.valueOf(PropertiesParser.parse("type = x\na {\n b = 1\n e = {\n d = 2\n}\n")), "value with a bracket from a version that didn't protect it");
        assertEquals("x[a{}, }{}]", String.valueOf(PropertiesParser.parse("type = x\na {\n}{\n}\n")), "both brackets in one line");
        assertEquals("y[]", String.valueOf(PropertiesParser.parse("type = x\n}\ntype = y\n")), "type more than once");
        assertEquals("[]", String.valueOf(PropertiesParser.parse("type =")), "empty type");
        for (String unreadable : List.of("", "\n\n", "a {\n}\n", "type\n", "type = x\n{\n}\n", "type = x\n a {\n {{ \n}\n")) assertNull(PropertiesParser.parse(unreadable), unreadable);
    }

    @Test
    void strictReadingRefusesDamagedFiles() {
        String text = "type = x\n\na {\n  b = 1\n}\n\nc {\n  d = 2\n}\n";
        assertEquals("x[a{b=1}, c{d=2}]", String.valueOf(PropertiesParser.parseStrict(text)));
        assertNull(PropertiesParser.parseStrict(text.substring(0, text.length() - 2)));
        for (String damaged : List.of("", "a {\n}", "type =\na {\n}", "type = x\n}", "type = x\na {\nb {\n}", "type = x\n{\n}")) assertNull(PropertiesParser.parseStrict(damaged), damaged);
    }

    @Test
    void everyTextGetsReadByTheRulesOfTheFormat() {
        SplittableRandom random = new SplittableRandom(5L);
        for (int i = 0; i < 20_000; i++) {
            String text = "type = x\n" + randomText(random, 30);
            assertEquals(readSlowly(text), describe(new PropertiesReader(text).read()), text);
        }
    }

    @Test
    void everyValueSurvivesSavingAndLoading() {
        SplittableRandom random = new SplittableRandom(7L);
        for (int i = 0; i < 20_000; i++) {
            PropertyContainer container = new PropertyContainer("box");
            for (int property = 0; property < 4; property++) container.putProperty("key_" + property, randomText(random, 8));
            String text = PropertiesParser.serialize(set("x", container, new PropertyContainer("next")));
            PropertyContainerSet loaded = PropertiesParser.parseStrict(text);
            assertNotNull(loaded, text);
            assertEquals(2, loaded.getContainers().size(), text);
            assertEquals(container.getProperties(), loaded.getContainers().getFirst().getProperties(), text);
        }
    }

    @Test
    void programsThatDontKnowTheGuardStillReadValuesWithABracketAtTheEnd() {
        PropertyContainer container = new PropertyContainer("box");
        List<String> values = List.of("{", "if (a) {", "tabs {\t \u00A0", "{\u200C", "line\n{");
        for (String value : values) container.putProperty("key" + values.indexOf(value), value);
        container.putProperty("last", "b");

        Map<String, String> properties = readSlowlyWithoutGuard(PropertiesParser.serialize(set("x", container))).getFirst();
        assertEquals("b", properties.get("last"));
        for (String value : values) assertEquals(value + "\u200C", properties.get("key" + values.indexOf(value)));
    }

    @Test
    void filesKeepTheirContent(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("new_directory").resolve("layout.txt");
        PropertyContainer container = new PropertyContainer("element");
        container.putProperty("label", "Grüße 😀");
        PropertiesParser.write(file, set("layout", container));
        assertEquals("layout[element{label=Grüße 😀}]", String.valueOf(PropertiesParser.read(file)));

        Files.writeString(file, "\uFEFF" + Files.readString(file));
        assertNotNull(PropertiesParser.read(file), "byte order marks of Windows editors");
        Files.writeString(file, "something else");
        assertNull(PropertiesParser.read(file));
        assertThrows(IOException.class, () -> PropertiesParser.read(directory.resolve("missing.txt")));
    }

    @Test
    void streamsStayOpenAndNeverGetReadPartially() throws IOException {
        byte[] content = "type = x\na {\n b = 1\n}\n".getBytes(StandardCharsets.UTF_8);
        boolean[] closed = new boolean[1];
        InputStream borrowed = new ByteArrayInputStream(content) {

            @Override
            public void close() {
                closed[0] = true;
            }

        };
        assertEquals("x[a{b=1}]", String.valueOf(PropertiesParser.read(borrowed)));
        assertFalse(closed[0]);

        InputStream failing = new InputStream() {

            private int position;

            @Override
            public int read() throws IOException {
                if (this.position == content.length) throw new IOException("Connection lost");
                return content[this.position++];
            }

            // The normal version of this method hides errors after the first byte
            @Override
            public int read(byte[] target, int offset, int length) throws IOException {
                target[offset] = (byte) this.read();
                return 1;
            }

        };
        assertThrows(IOException.class, () -> PropertiesParser.read(failing));
    }

    private static PropertyContainerSet set(String type, PropertyContainer... containers) {
        PropertyContainerSet set = new PropertyContainerSet(type);
        for (PropertyContainer container : containers) set.putContainer(container);
        return set;
    }

    private static String randomText(SplittableRandom random, int maxParts) {
        StringBuilder text = new StringBuilder();
        for (int parts = random.nextInt(maxParts); parts > 0; parts--) text.append(PARTS[random.nextInt(PARTS.length)]);
        return text.toString();
    }

    private static String describe(PropertyContainerSet set) {
        return (set != null) ? set.toString() : null;
    }

    /**
     * The rules of the format, written down as simple as possible. Existing files depend on every detail of this, so never change it to make a test pass.
     */
    private static String readSlowly(String text) {
        String type = null;
        PropertyContainer open = null;
        List<PropertyContainer> containers = new ArrayList<>();
        for (String line : text.split("[\\r\\n]")) {
            String compactLine = line.replaceAll("[\\p{Z}\\s]+", "");
            if ((open == null) && compactLine.startsWith("type=")) {
                type = compactLine.substring(5);
            } else if (compactLine.endsWith("{")) {
                if (compactLine.matches("\\{+")) return null;
                if (open != null) containers.add(open);
                open = new PropertyContainer(compactLine.substring(0, compactLine.indexOf('{')));
            } else if ((open != null) && compactLine.startsWith("}")) {
                containers.add(open);
                open = null;
            } else if ((open != null) && line.contains("=")) {
                String value = line.substring(line.indexOf('=') + 1).replaceFirst("^ ", "");
                if (value.matches(".*\\{[\\p{Z}\\s\\u200C]*\\u200C")) value = value.substring(0, value.length() - 1);
                open.putProperty(compactLine.substring(0, compactLine.indexOf('=')), value.replace(LINE_BREAK, "\n"));
            }
        }
        return type + containers;
    }

    private static List<Map<String, String>> readSlowlyWithoutGuard(String text) {
        List<Map<String, String>> containers = new ArrayList<>();
        for (String line : text.split("\n")) {
            String compactLine = line.replaceAll("[\\p{Z}\\s]+", "");
            if (compactLine.endsWith("{")) {
                containers.add(new LinkedHashMap<>());
            } else if (!containers.isEmpty() && line.contains(" = ")) {
                String[] property = line.split(" = ", 2);
                containers.getLast().put(property[0].trim(), property[1].replace(LINE_BREAK, "\n"));
            }
        }
        return containers;
    }

}
