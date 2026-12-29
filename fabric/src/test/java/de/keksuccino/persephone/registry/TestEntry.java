package de.keksuccino.persephone.registry;

import de.keksuccino.persephone.parameter.Parameter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * An entry for registry tests that counts how often the registry asks for things. Everything except for the identifier can get changed after creating it.
 */
class TestEntry implements Describable {

    final AtomicInteger legacyIdentifierReads = new AtomicInteger();
    final AtomicInteger parameterReads = new AtomicInteger();
    final AtomicInteger registeredCalls = new AtomicInteger();
    List<Parameter> parameters = List.of();
    Runnable onRegistered = () -> {};
    private final String identifier;
    private final List<String> legacyIdentifiers;

    TestEntry(@NotNull String identifier, @NotNull String... legacyIdentifiers) {
        this.identifier = identifier;
        this.legacyIdentifiers = List.of(legacyIdentifiers);
    }

    @Override
    @NotNull
    public String getIdentifier() {
        return this.identifier;
    }

    @Override
    @NotNull
    public List<String> getLegacyIdentifiers() {
        this.legacyIdentifierReads.incrementAndGet();
        return this.legacyIdentifiers;
    }

    @Override
    @NotNull
    public String getDisplayName() {
        return this.identifier;
    }

    @Override
    @Nullable
    public String getDescription() {
        return null;
    }

    @Override
    @NotNull
    public Category getCategory() {
        return Category.OTHER;
    }

    @Override
    @NotNull
    public List<Parameter> getParameters() {
        this.parameterReads.incrementAndGet();
        return this.parameters;
    }

    @Override
    public void onRegistered() {
        this.registeredCalls.incrementAndGet();
        this.onRegistered.run();
    }

    @Override
    public String toString() {
        return this.identifier;
    }

}
