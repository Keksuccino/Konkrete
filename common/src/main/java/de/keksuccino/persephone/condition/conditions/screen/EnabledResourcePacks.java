package de.keksuccino.persephone.condition.conditions.screen;

import de.keksuccino.persephone.text.FormattingCodes;
import net.minecraft.locale.Language;
import net.minecraft.server.packs.repository.Pack;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Knows the IDs and titles of all enabled resource packs.
 *
 * <p>Fabric has an own pack for every mod, so there can be hundreds of them. That's why their titles don't get built for every check, but only after the packs or the language of the game changed. Works in every thread.</p>
 */
@ApiStatus.Internal
public final class EnabledResourcePacks {

    @Nullable
    private volatile Names current;

    /**
     * @param packs The enabled packs, directly from the {@link net.minecraft.server.packs.repository.PackRepository}. It never changes its list, and creates a new one instead, so the same list always has the same packs.
     * @param pack The ID or title of a pack. Upper and lower case don't matter, and formatting codes can have both prefixes.
     */
    public boolean contains(@NotNull Collection<Pack> packs, @NotNull String pack) {
        String name = normalize(pack);
        return !name.isEmpty() && this.getNames(packs).names().contains(name);
    }

    @NotNull
    private Names getNames(@NotNull Collection<Pack> packs) {
        Names names = this.current;
        // The game creates a new language object after every change of the language and every reload of the resources
        Language language = Language.getInstance();
        if ((names == null) || (names.packs() != packs) || (names.language() != language)) {
            names = new Names(packs, language, read(packs));
            this.current = names;
        }
        return names;
    }

    @NotNull
    private static Set<String> read(@NotNull Collection<Pack> packs) {
        Set<String> names = new HashSet<>();
        for (Pack pack : packs) {
            names.add(normalize(pack.getId()));
            names.add(normalize(pack.getTitle().getString()));
        }
        return names;
    }

    /**
     * Many packs have formatting codes in the names of their files, and people can only type the ones with {@code &}.
     */
    @NotNull
    private static String normalize(@NotNull String name) {
        return FormattingCodes.toAmpersands(name).strip().toLowerCase(Locale.ROOT);
    }

    /**
     * @param names The IDs and titles. Never gets changed.
     */
    private record Names(@NotNull Collection<Pack> packs, @NotNull Language language, @NotNull Set<String> names) {
    }

}
