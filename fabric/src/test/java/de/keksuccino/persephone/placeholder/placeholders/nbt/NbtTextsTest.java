package de.keksuccino.persephone.placeholder.placeholders.nbt;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NbtTextsTest {

    @BeforeAll
    static void setUpMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "5 | value | 1 | 5",
            "5 | null | 1 | 5",
            "5 | '' | 2 | 10",
            "5 | json | 2 | 10",
            "5 | unknown | 2 | 10",
            "5 | value | NaN | 5",
            "20.0f | value | 0.5 | 10.0f",
            "5b | SNBT | 2 | 5b",
            "5 | string | 2 | ''",
            "\"Hello\" | value | 1 | Hello",
            "\"Hello\" | string | 1 | Hello",
            "\"Hello\" | snbt | 1 | \"Hello\"",
            "[1,2] | value | 2 | [1,2]",
            "[1,2] | json | 2 | [1,2]",
            "{a:1} | value | 2 | {a:1}",
            "{a:1} | string | 1 | ''"
    })
    void dataHasMultipleFormats(String data, String returnType, double scale, String expected) throws CommandSyntaxException {
        assertEquals(expected, toText(data, returnType, scale));
    }

    @Test
    void compoundsBecomeTextComponents() throws CommandSyntaxException {
        assertEquals("{a: 1}", ComponentConverter.fromJson(toText("{a:1}", "json", 1.0D)).getString());
    }

    private static String toText(String data, @Nullable String returnType, double scale) throws CommandSyntaxException {
        return NbtTexts.toText(TagParser.parseCompoundFully("{tag:" + data + "}").get("tag"), returnType, scale, RegistryAccess.EMPTY);
    }

}
