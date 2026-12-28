package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;

/**
 * Variables of a mod that people can use as {@code $$name} in all texts with placeholders. Register it with {@link VariableReferences#addSource(VariableSource)}.
 *
 * <p>Gets called for every {@code $$} of every parsed text and in many threads, so it has to be fast and thread-safe. It must never parse placeholders itself while it holds a lock.</p>
 */
@FunctionalInterface
public interface VariableSource extends VariableReferences.ReferenceLookup {

    /**
     * Resolves all variables of a text, like {@link VariableReferences#resolve(String, VariableReferences.ReferenceLookup)}. Override this if all variables of a text should get their values from the
     * same moment, for example by holding a lock the whole time. Only gets called if no other mod has variables. Otherwise, {@link #find(String, int)} gets called for every variable.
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
