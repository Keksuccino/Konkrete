package de.keksuccino.persephone.media.subtitle.ass.script;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NumberReaderTest {

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {"12.5,12.5,4", " -.5x,-0.5,4", "+7.,7,3", "1e2,100,3", "1E-2,0.01,4", "5e,5,2", "1.2.3,1.2,3", "0x10,0,1", "-,0,0", ".,0,0", "abc,0,0", "'',0,0", "0.1,0.1,3", "123456789012345678901,123456789012345680000,21", "1e-999,0,6", "000.250,0.25,7"})
    void readsDoubles(String text, double expected, int length) {
        byte[] data = text.getBytes(StandardCharsets.US_ASCII);
        NumberReader reader = new NumberReader(data, 0, data.length);
        assertEquals(length > 0, reader.readDouble());
        assertEquals(expected, reader.getValue());
        assertEquals(length, reader.getPosition());
    }

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {"12,12,18", " -5x,-5,-5", "+3,3,3", "FF,0,255", "0xFf,0,255", "99999999999,2147483647,2147483647", "-99999999999,-2147483648,-2147483648", "- 5,0,0", "'',0,0"})
    void readsArguments(String text, int decimal, int hexadecimal) {
        byte[] data = text.getBytes(StandardCharsets.US_ASCII);
        assertEquals(decimal, NumberReader.parseInt(data, 0, data.length, 10));
        assertEquals(hexadecimal, NumberReader.parseInt(data, 0, data.length, 16));
    }

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {"12,12", " -5 x,-5", "&H00FF10&,65296", "&hfF,255", "0x10,16", "&H-1,-1", "&H0x1F,31", " &H10,0", "4294967295,-1", "4294967297,1", "&HFFFFFFFFF,-1", "abc,0"})
    void readsFields(String text, int expected) {
        byte[] data = text.getBytes(StandardCharsets.US_ASCII);
        assertEquals(expected, NumberReader.parseField(data, 0, data.length));
    }

}
