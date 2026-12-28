package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.placeholder.TestPlaceholderCaching;
import de.keksuccino.persephone.placeholder.TestPlaceholders;
import de.keksuccino.persephone.placeholder.VariableReferences;
import de.keksuccino.persephone.placeholder.VariableSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(TestPlaceholderCaching.class)
class MarkdownTextSourceTest {

    private final MarkdownTextSource source = new MarkdownTextSource();
    private final Variable variable = new Variable();

    /** The variable {@code $$markdown_test}. */
    private static final class Variable implements VariableSource {

        private static final String NAME = "markdown_test";
        private String value = "one";
        private long revision = 0L;
        private int lookups = 0;

        @Override
        public VariableReferences.Reference find(@NotNull String text, int nameStart) {
            this.lookups++;
            return text.startsWith(NAME, nameStart) ? new VariableReferences.Reference(NAME.length(), this.value) : null;
        }

        @Override
        public long getRevision() {
            return this.revision;
        }

        private void set(String value) {
            this.value = value;
            this.revision++;
        }

    }

    @AfterEach
    void removeVariable() {
        VariableReferences.removeSource(this.variable);
    }

    private String parsedText() {
        this.source.update();
        return this.source.getParsedText();
    }

    @Test
    void everythingThatMeansALineBreakBecomesOne() {
        this.source.setText("a%n%b\\nc\r\nd\re<br>\nf");
        assertEquals("a\nb\nc\nd\ne\nf", this.parsedText());
        this.source.setRemoveHtmlBreaks(false);
        assertEquals("a\nb\nc\nd\ne<br>\nf", this.parsedText());
    }

    @Test
    void placeholdersOnlyGetReplacedIfTheTextIsMeantToHaveThem() {
        this.source.setText(TestPlaceholders.echo("x"));
        assertEquals(TestPlaceholders.echo("x"), this.parsedText());
        this.source.setSupplier(new MarkdownPlaceholderText("&a " + TestPlaceholders.echo("x")));
        assertEquals("&a x", this.parsedText());
        assertEquals("&a x", this.source.getText());
    }

    @Test
    void tooLongTextsShowAnErrorInstead() {
        this.source.setText("a".repeat(MarkdownRenderer.MAX_TEXT_LENGTH));
        assertEquals(MarkdownRenderer.MAX_TEXT_LENGTH, this.parsedText().length());
        this.source.setSupplier(() -> "a".repeat(MarkdownRenderer.MAX_TEXT_LENGTH + 1));
        assertFalse(this.parsedText().isEmpty());
        assertTrue(this.parsedText().length() < 200);
    }

    @Test
    void unchangedPlaceholdersKeepTheSameObject() {
        TestPlaceholders.setValue("markdown_same", "1");
        MarkdownPlaceholderText text = new MarkdownPlaceholderText("long text " + TestPlaceholders.value("markdown_same") + TestPlaceholders.value("markdown_same"));
        String first = text.get();
        assertEquals("long text 11", first);
        assertSame(first, text.get());
        TestPlaceholders.setValue("markdown_same", "2");
        assertEquals("long text 22", text.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"text $$markdown_test", "$$markdown_test"})
    void referencesFollowTheirVariable(String text) {
        VariableReferences.addSource(this.variable);
        MarkdownPlaceholderText resolved = new MarkdownPlaceholderText(text);
        String first = resolved.get();
        assertTrue(first.endsWith("one"));
        int lookups = this.variable.lookups;
        assertSame(first, resolved.get());
        assertEquals(lookups, this.variable.lookups);
        this.variable.set("two");
        assertTrue(resolved.get().endsWith("two"));
    }

    @Test
    void referencesCanStartInsideOfPlaceholdersOrNextToThem() {
        VariableReferences.addSource(this.variable);
        MarkdownPlaceholderText inside = new MarkdownPlaceholderText(TestPlaceholders.echo("$$markdown_test"));
        MarkdownPlaceholderText nextTo = new MarkdownPlaceholderText("$" + TestPlaceholders.echo("$markdown_test"));
        MarkdownPlaceholderText name = new MarkdownPlaceholderText("$$" + TestPlaceholders.echo("markdown_test"));
        for (MarkdownPlaceholderText text : new MarkdownPlaceholderText[] {inside, nextTo, name}) assertEquals("one", text.get());
        this.variable.set("two");
        for (MarkdownPlaceholderText text : new MarkdownPlaceholderText[] {inside, nextTo, name}) assertEquals("two", text.get());
    }

    @Test
    void textsWithoutReferencesIgnoreVariables() {
        VariableReferences.addSource(this.variable);
        MarkdownPlaceholderText text = new MarkdownPlaceholderText("costs 5$ or $$");
        String first = text.get();
        this.variable.set("two");
        assertSame(first, text.get());
    }

    /**
     * Placeholders are code of others, and nothing stops them from asking for the size of the text they are in.
     */
    @Test
    void suppliersCanAskTheRendererForItsSize() {
        MarkdownRenderer renderer = new MarkdownTestFont().renderer("", 100);
        renderer.setText(() -> "a".repeat(5 + (int) (renderer.getHeight() * 0.0F)));
        renderer.refresh(true);
        assertEquals(4 + 30, renderer.getContentWidth());
    }

    @Test
    void rendererOnlyParsesChangedTexts() {
        TestPlaceholders.setValue("markdown_frame", "1");
        MarkdownRenderer renderer = new MarkdownTestFont().renderer("", 100).setTextWithPlaceholders("**a** " + TestPlaceholders.value("markdown_frame"));
        assertNotEquals(4.0F, renderer.getContentWidth());
        MarkdownTextFragment fragment = renderer.fragments.getFirst();
        renderer.refresh(true);
        assertSame(fragment, renderer.fragments.getFirst());
        TestPlaceholders.setValue("markdown_frame", "234");
        renderer.refresh(true);
        assertNotSame(fragment, renderer.fragments.getFirst());
        assertEquals(4 + (5 * 6), renderer.getContentWidth());
    }

}
