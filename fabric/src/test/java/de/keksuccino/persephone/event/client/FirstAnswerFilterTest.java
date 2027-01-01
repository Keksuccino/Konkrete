package de.keksuccino.persephone.event.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FirstAnswerFilterTest {

    private boolean known = false;
    private final FirstAnswerFilter filter = new FirstAnswerFilter(() -> this.known);

    @Test
    void waitsForTheAnswerInTheMiddleOfTheGame() {
        Object session = new Object();
        assertFalse(this.filter.isOpen());
        this.filter.tick(session);
        this.filter.tick(session);
        assertFalse(this.filter.isOpen());

        this.known = true;
        this.filter.tick(session);
        assertTrue(this.filter.isOpen());

        // Everything stays new in later worlds, also before the server answered there
        this.known = false;
        this.filter.tick(null);
        this.filter.tick(new Object());
        assertTrue(this.filter.isOpen());
    }

    @Test
    void waitsForNothingIfTheAnswerIsAlreadyThere() {
        this.known = true;
        this.filter.tick(new Object());
        assertTrue(this.filter.isOpen());
    }

    @Test
    void firstAnswerAfterJoiningIsNew() {
        this.filter.tick(null);
        assertTrue(this.filter.isOpen());
    }

    /** A server without Persephone never answers. */
    @Test
    void firstAnswerOfTheNextServerIsNew() {
        this.filter.tick(new Object());
        assertFalse(this.filter.isOpen());
        this.filter.tick(new Object());
        assertTrue(this.filter.isOpen());
    }

}
