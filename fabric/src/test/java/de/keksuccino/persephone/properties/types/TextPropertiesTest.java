package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.properties.PropertiesParser;
import de.keksuccino.persephone.properties.PropertyCodec;
import de.keksuccino.persephone.properties.PropertyContainer;
import de.keksuccino.persephone.properties.PropertyContainerSet;
import de.keksuccino.persephone.rendering.DrawableColor;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests {@link StringProperty}, {@link ColorProperty} and {@link ListProperty}.
 */
class TextPropertiesTest {

    @Test
    void placeholdersOnlyChangeTheTextToShow() {
        StringProperty property = new StringProperty("text", null);
        assertNull(property.getString());
        property.setTextResolver(text -> text.replace("{name}", "Steve"));
        property.set("Hi {name}");
        assertEquals("Hi Steve", property.getString());
        assertEquals("Hi {name}", property.get());
        property.setTextResolver(null);
        assertFalse(property.supportsPlaceholders());
        assertEquals("Hi {name}", property.getString());
    }

    @Test
    void placeholdersWorkWithoutAnySetup() {
        StringProperty property = new StringProperty("text", "Hello!");
        assertTrue(property.supportsPlaceholders());
        assertEquals("Hello!", property.getString());
    }

    @Test
    void colorsFollowTheirText() {
        String[] placeholder = {"#FF0000"};
        ColorProperty property = new ColorProperty("color", "#00FF00");
        assertEquals(0xFF00FF00, property.getDrawable().argb());
        property.setTextResolver(text -> text.replace("{color}", placeholder[0]));
        property.set("{color}");
        assertEquals(0xFFFF0000, property.getDrawable().argb());
        placeholder[0] = "#0000FF80";
        assertEquals("#0000FF80", property.getHex());
        assertEquals(0x800000FF, property.getDrawable().argb());
        placeholder[0] = "no color";
        assertEquals(DrawableColor.WHITE, property.getDrawable());
        property.set(null);
        assertEquals("#00FF00", property.getHex());
        assertEquals("#FFFFFF", new ColorProperty("color", null).getHex());
    }

    @Test
    void noColorSurvivesSavingAndLoading() {
        ColorProperty property = new ColorProperty("color", "#112233").setOptional(true);
        assertTrue(property.hasColor());
        property.set(ColorProperty.NO_COLOR);
        PropertyContainer container = new PropertyContainer("box");
        property.serialize(container);

        ColorProperty loaded = new ColorProperty("color", "#112233").setOptional(true);
        loaded.deserialize(saveAndLoad(container));
        assertEquals(ColorProperty.NO_COLOR, loaded.get());
        assertFalse(loaded.hasColor());
        assertFalse(loaded.isDefault());
        assertFalse(new ColorProperty("color", null).hasColor());
    }

    @Test
    void listsKeepEveryEntry() {
        List<String> entries = List.of("", "a, b", "\"quoted\"", "[1]", "two\nlines", "{", "\\n", "<b>");
        ListProperty<String> property = ListProperty.ofStrings("list", List.of("default"));
        property.set(entries);
        PropertyContainer container = new PropertyContainer("box");
        property.serialize(container);
        property.resetToDefault().deserialize(saveAndLoad(container));
        assertEquals(entries, property.get());
        assertEquals(List.of(), property.set(List.of()).deserialize(saveAndLoad(serialize(property))).get());
    }

    @Test
    void listsLeaveOutInvalidEntries() {
        ListProperty<Integer> property = new ListProperty<>("list", List.of(1), PropertyCodec.INTEGER);
        PropertyContainer container = new PropertyContainer("box");
        container.putProperty("list", "[\"2\", 3, null, \"x\", [4], {}]");
        assertEquals(List.of(2, 3), property.deserialize(container).get());
        for (String invalid : List.of("", "2, 3", "{\"a\":1}", "[1")) {
            container.putProperty("list", invalid);
            assertEquals(List.of(1), property.set(List.of()).deserialize(container).get(), invalid);
        }
    }

    @Test
    void listsCantGetChangedFromOutside() {
        List<String> source = new ArrayList<>(List.of("a"));
        ListProperty<String> property = ListProperty.ofStrings("list", source);
        property.set(source);
        source.add("b");
        assertEquals(List.of("a"), property.get());
        assertEquals(List.of("a"), property.getDefault());
        assertThrows(UnsupportedOperationException.class, () -> property.getOrDefault().add("c"));
    }

    private static PropertyContainer serialize(ListProperty<?> property) {
        PropertyContainer container = new PropertyContainer("box");
        property.serialize(container);
        return container;
    }

    private static PropertyContainer saveAndLoad(PropertyContainer container) {
        PropertyContainerSet set = new PropertyContainerSet("test");
        set.putContainer(container);
        return PropertiesParser.parseStrict(PropertiesParser.serialize(set)).getContainers().getFirst();
    }

}
