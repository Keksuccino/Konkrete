package de.keksuccino.persephone.util;

import org.junit.jupiter.api.Test;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CloseableUtilsTest {

    @Test
    void everythingGetsClosedWithoutExceptions() {
        List<String> closed = new ArrayList<>();
        Closeable closeable = () -> {
            closed.add("closeable");
            throw new IOException();
        };
        AutoCloseable autoCloseable = () -> {
            closed.add("autoCloseable");
            throw new Exception();
        };
        assertDoesNotThrow(() -> CloseableUtils.closeQuietly(closeable));
        assertDoesNotThrow(() -> CloseableUtils.closeQuietly(autoCloseable));
        assertDoesNotThrow(() -> CloseableUtils.closeQuietly(null));
        assertEquals(List.of("closeable", "autoCloseable"), closed);
    }

}
