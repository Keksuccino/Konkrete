package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class TextCaseTest {

    @ParameterizedTest
    @CsvSource(quoteCharacter = '`', textBlock = """
            UPPER,      Hello straße,               HELLO STRASSE
            LOWER,      HELLO World,                hello world
            TITLE,      hello WORLD-wide,           Hello World-Wide
            TITLE,      it's 2nd PLACE don’t,       It's 2nd Place Don’t
            TITLE,      ßa cafe\u0301s,             ßa Cafe\u0301s
            SENTENCE,   HELLO WORLD! "yes"? ok,     Hello world! "Yes"? Ok
            SENTENCE,   version 1.5 of example.com, Version 1.5 of example.com
            SENTENCE,   3 APPLES. two,              3 apples. Two
            SENTENCE,   ΟΔΥΣΣΕΥΣ ΟΔΥΣΣΕΥΣ,          Οδυσσευς οδυσσευς
            LOWER,      ΟΔΥΣ§lΣΕΥ§lΣ,               οδυσ§lσευ§lς
            TITLE,      final fantasy Ⅳ,            Final Fantasy Ⅳ
            TITLE,      İSTANBUL,                   İstanbul
            ALTERNATING, Hello World,               hElLo WoRlD
            TOGGLE,     Hello Wörld 1ß,             hELLO wÖRLD 1ß
            SNAKE,      parseXMLFile2,              parse_xml_file_2
            SNAKE,      ` --Tim's  Best_Name! `,    tims_best_name
            SNAKE,      İstanbul 2Beta 1️⃣,           istanbul_2_beta_1
            SNAKE,      XMLE\u0301tat cafe\u0301,       xml_e\u0301tat_cafe\u0301
            KEBAB,      Hello World,                hello-world
            CONSTANT,   helloWorld,                 HELLO_WORLD
            CAMEL,      Hello big WORLD,            helloBigWorld
            PASCAL,     hello_big-world,            HelloBigWorld
            """)
    void convertsText(TextCase textCase, String text, String expected) {
        assertEquals(expected, textCase.convert(text));
    }

    @ParameterizedTest
    @CsvSource({
            "UPPER,§ahi &bho §Lx,§aHI &BHO §LX", "LOWER,§AHI,§Ahi", "TITLE,fo§lo ba§ar§r baz,Fo§lo Ba§ar§r Baz", "SENTENCE,§Ahi. §lHO,§AHi. §lHo",
            "ALTERNATING,he§lllo,hE§llLo", "TOGGLE,§aAb,§aaB", "SNAKE,§aMy§lName XM§lLFile,my_name_xml_file", "PASCAL,§ahe§bllo wor§cld,HelloWorld"
    })
    void keepsFormattingCodes(TextCase textCase, String text, String expected) {
        assertEquals(expected, textCase.convert(text));
    }

    @Test
    void ampersandsOnlyStartCodesIfWanted() {
        assertEquals("ROCK&ROLL &ASTEVE", TextCase.UPPER.convert("rock&roll &asteve"));
        assertEquals("ROCK&rOLL &aSTEVE &X &", TextCase.UPPER.convert("rock&roll &asteve &x &", true));
        assertEquals("&aHello &lWorld", TextCase.TITLE.convert("&ahello &lworld", true));
        assertEquals("&aHello. &lWorld", TextCase.SENTENCE.convert("&aHELLO. &lWORLD", true));
        assertEquals("&ahE&llLo", TextCase.ALTERNATING.convert("&aHe&lllo", true));
        assertEquals("&aAb", TextCase.TOGGLE.convert("&aaB", true));
        // Converting the letters must not create new codes
        assertEquals("R&B Rock&Roll", TextCase.TITLE.convert("R&B ROCK&ROLL", true));
        assertEquals("Black&Decker", TextCase.SENTENCE.convert("BLACK&DECKER", true));
        assertEquals("r&B x&y", TextCase.LOWER.convert("R&B X&Y", true));
        assertEquals("r&b", TextCase.LOWER.convert("R&B"));
        assertEquals("hello_world", TextCase.SNAKE.convert("&aHello&l World", true));
        assertEquals("r_b", TextCase.SNAKE.convert("R&B"));
    }

    @ParameterizedTest
    @EnumSource
    void handlesEmptyAndSpecialText(TextCase textCase) {
        assertEquals("", textCase.convert(""));
        assertEquals("", TextCase.SNAKE.convert("§a !?"));
        assertTrue(textCase.convert("中文😀𐐨").startsWith("中文"));
    }

    @Test
    void ignoresTheLanguageOfTheSystem() {
        Locale systemLocale = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr"));
            assertEquals("TITLE", TextCase.UPPER.convert("title"));
            assertEquals("id", TextCase.LOWER.convert("ID"));
            assertEquals("IdItem", TextCase.PASCAL.convert("ID item"));
            assertEquals("TITLE_ID", TextCase.CONSTANT.convert("title id"));
            assertTrue(StringUtils.startsWithIgnoreCase("ID", "id"));
            assertTrue(StringUtils.endsWithIgnoreCase("title", "TITLE"));
            assertEquals("id", TextCleaner.toSlug("ID"));
            assertTrue(SearchQuery.of("ID").matches("id"));
        } finally {
            Locale.setDefault(systemLocale);
        }
    }

}
