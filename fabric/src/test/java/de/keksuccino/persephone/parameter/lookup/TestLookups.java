package de.keksuccino.persephone.parameter.lookup;

import de.keksuccino.persephone.parameter.ParameterLookup;
import de.keksuccino.persephone.parameter.ParameterLookups;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Registers the real lookups like the game does it. That only works once, because lookups are global.
 */
final class TestLookups {

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        CommonLookups.registerAll();
        ClientLookups.registerAll();
    }

    private TestLookups() {
    }

    static ParameterLookup find(@NotNull Identifier id) {
        return ParameterLookups.get(id);
    }

    static List<String> getValues(@NotNull Identifier id) {
        return getValues(find(id).getEntries());
    }

    static List<String> getValues(@NotNull List<ParameterLookup.Entry> entries) {
        return entries.stream().map(ParameterLookup.Entry::value).toList();
    }

}
