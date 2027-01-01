package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;

/**
 * Variables of a mod that people can use as {@code $$name} in all texts with placeholders. Register it with {@link VariableReferences#addSource(VariableSource)}. For variables that only exist for one
 * text or one thing that runs, use {@link LocalVariables} instead.
 *
 * <p>Gets called for every {@code $$} of every parsed text and in many threads, so it has to be fast and thread-safe. <b>Never parse placeholders while you hold a lock that this needs too.</b>
 * Placeholders can run code of other mods, which can wait for another thread. If that thread parses a text with a variable, it waits for your lock, so both wait forever and the game freezes.</p>
 *
 * <p>Values get inserted into texts exactly as they are, so placeholders, {@code $$} references and {@code &} formatting codes in them stay the way they are written. It's different if a variable
 * stands in the parameter of a placeholder: what the placeholder returns gets parsed again, and that can contain the value. So values that other people wrote have to be escaped, see
 * {@link Placeholder#getReplacementFor}.</p>
 */
@FunctionalInterface
public interface VariableSource extends VariableReferences.ReferenceLookup {

    /**
     * Resolves all variables of a text, like {@link VariableReferences#resolve(String, VariableReferences.ReferenceLookup)}. Override this if all variables of a text should get their values from the
     * same moment, for example by holding a lock the whole time. Only gets called if no other mod has variables and the text has no {@link LocalVariables}. Otherwise, {@link #find(String, int)} gets
     * called for every variable.
     */
    @NotNull
    default String resolve(@NotNull String text) {
        return VariableReferences.resolve(text, this);
    }

    /**
     * A number that increases whenever a variable gets added, removed or a new value, so code that shows texts for a long time only has to parse them again after that.
     * Reading it should cost about as much as reading a field. By default, the number is always a new one, so that code has to parse its texts all the time.
     */
    default long getRevision() {
        return System.nanoTime();
    }

}
