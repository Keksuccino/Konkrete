package de.keksuccino.persephone.level;

import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SessionValueTest {

    private final AtomicReference<Object> session = new AtomicReference<>(new Object());
    private final SessionValue<String> value = new SessionValue<>(this.session::get);

    @Test
    void valueOnlyExistsInItsSession() {
        Object first = this.session.get();
        assertNull(this.value.get());
        this.value.set("a");
        assertEquals("a", this.value.get());

        this.session.set(new Object());
        assertNull(this.value.get());
        this.session.set(null);
        assertNull(this.value.get());

        this.session.set(first);
        this.value.set(null);
        assertNull(this.value.get());
    }

    @Test
    void valuesWithoutSessionGetIgnored() {
        this.session.set(null);
        this.value.set("a");
        this.session.set(new Object());

        assertNull(this.value.get());
    }

}
