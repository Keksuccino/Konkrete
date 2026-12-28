package de.keksuccino.persephone.placeholder.placeholders.nbt;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ClientNbtPlaceholderTest {

    @BeforeAll
    static void setUpMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "5 | value | null | 5",
            "5 | null | null | 5",
            "5 | '' | 2 | 10",
            "5 | json | 2 | 10",
            "5 | unknown | ' 2 ' | 10",
            "5 | value | abc | 5",
            "20.0f | value | 0.5 | 10.0f",
            "5b | SNBT | 2 | 5b",
            "5 | string | null | ''",
            "\"Hello\" | value | null | Hello",
            "\"Hello\" | string | null | Hello",
            "\"Hello\" | snbt | null | \"Hello\"",
            "[1,2] | value | null | [1,2]",
            "[1,2] | json | null | [1,2]",
            "{a:1} | value | null | {a:1}",
            "{a:1} | string | null | ''"
    })
    void resultsHaveMultipleFormats(String data, String returnType, String scale, String expected) throws CommandSyntaxException {
        assertEquals(expected, toText(data, returnType, scale));
    }

    @Test
    void compoundsBecomeTextComponents() throws CommandSyntaxException {
        String json = toText("{a:1}", "json", null);

        assertEquals("{a: 1}", ComponentConverter.fromJson(json).getString());
    }

    @Test
    void textsOnlyGetParsedOnce() {
        List<String> parsed = new ArrayList<>();
        ParsedTexts<Integer> texts = new ParsedTexts<>(2, text -> {
            parsed.add(text);
            return text.equals("invalid") ? null : text.length();
        });

        assertEquals(3, texts.get("one"));
        assertNull(texts.get("invalid"));
        assertEquals(3, texts.get("one"));
        assertNull(texts.get("invalid"));
        assertEquals(List.of("one", "invalid"), parsed);

        // Only has space for two, so this removes the one that nobody needed for the longest time
        texts.get("three");
        texts.get("invalid");
        texts.get("one");
        assertEquals(List.of("one", "invalid", "three", "one"), parsed);
    }

    private static String toText(String data, @Nullable String returnType, @Nullable String scale) throws CommandSyntaxException {
        Tag tag = TagParser.parseCompoundFully("{tag:" + data + "}").get("tag");
        Map<String, String> values = new HashMap<>();
        if (returnType != null) values.put("return_type", returnType);
        if (scale != null) values.put("scale", scale);
        return ClientNbtPlaceholder.toText(tag, DeserializedPlaceholderString.build("nbt_data_get", values), RegistryAccess.EMPTY);
    }

}
