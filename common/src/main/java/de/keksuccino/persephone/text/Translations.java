package de.keksuccino.persephone.text;

import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinClientLanguage;
import de.keksuccino.persephone.platform.Services;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Works with the translations of the current game language. Dedicated servers only know the English translations of Minecraft, and depending on the mod loader, the ones of mods.<br>
 * The results don't change when the player selects a different language, so get them again when the text gets rebuilt. Use {@link Component#translatable(String)} for everything else.
 */
public final class Translations {

    private static final String DIGIT_GROUP_SEPARATOR_KEY = "persephone.text.digit_group_separator";

    private Translations() {
    }

    /**
     * @return If there is a translation in the current language or in English.
     */
    public static boolean exists(@NotNull String key) {
        return Language.getInstance().has(key);
    }

    /**
     * @return The translation, or NULL if there is none, for texts that should get left out then instead of showing the key.
     */
    @Nullable
    public static String find(@NotNull String key) {
        return exists(key) ? Component.translatable(key).getString() : null;
    }

    /**
     * Gets the name of something that always needs one.
     *
     * @param key NULL if there is no translation.
     * @param identifier Becomes the name if there is no translation, in a readable version, so {@code mouse_pos_x} becomes {@code Mouse Pos X}.
     */
    @NotNull
    public static String getName(@Nullable String key, @NotNull String identifier) {
        String name = (key != null) ? find(key) : null;
        return (name != null) ? name : TextCase.TITLE.convert(identifier.replace('_', ' ').replace('-', ' ').strip());
    }

    /**
     * @return All translation keys of Minecraft, mods and resource packs, for example for suggestions. Always empty on dedicated servers.
     */
    @NotNull
    @UnmodifiableView
    public static Set<String> getKeys() {
        // The class of the client language doesn't exist on dedicated servers
        if (!Services.PLATFORM.isOnClient()) return Set.of();
        return (Language.getInstance() instanceof ClientLanguage language) ? ((AccessorMixinClientLanguage)language).get_storage_Persephone().keySet() : Set.of();
    }

    /**
     * Gets a translation with multiple lines, for example for tooltips. It can have line breaks, or be split into the numbered keys {@code key.1}, {@code key.2} and so on, which
     * makes it possible for resource packs to add and remove lines. If the key itself exists, the numbered ones don't get used.
     *
     * @param arguments Replace {@code %s} in all lines. They get the formatting of the text around them, also if it comes from formatting codes. Components become normal text.
     * @return At least one line. Like in the rest of Minecraft, that's the key itself if there is no translation.
     */
    @NotNull
    public static List<Component> getLines(@NotNull String key, @NotNull Object... arguments) {
        Language language = Language.getInstance();
        Object[] textArguments = Arrays.stream(arguments).map(argument -> (argument instanceof Component component) ? ComponentConverter.toPlainText(component) : argument).toArray();
        if (language.has(key) || !language.has(key + ".1")) return getLines(language, key, textArguments);
        List<Component> lines = new ArrayList<>();
        for (int i = 1; language.has(key + "." + i); i++) lines.addAll(getLines(language, key + "." + i, textArguments));
        return lines;
    }

    @NotNull
    private static List<Component> getLines(@NotNull Language language, @NotNull String key, @NotNull Object[] arguments) {
        String text = language.getOrDefault(key);
        try {
            text = String.format(Locale.ROOT, text, arguments);
        } catch (IllegalFormatException ignored) {
            // The translation has a mistake, like a single % or too many arguments, so it stays the way it is
        }
        return TextLines.splitLines(Component.literal(text));
    }

    /**
     * Formats a whole number like people write it in the current language, for example {@code 1,000,000} in English and {@code 1.000.000} in German.
     */
    @NotNull
    public static String formatNumber(long number) {
        return formatNumber(number, Language.getInstance());
    }

    /**
     * Formats a whole number like people write it in the given language, for example {@code 1.000.000} in German. For numbers in texts that are in that language, no matter which one the
     * game has right now. All others should use {@link #formatNumber(long)}.
     */
    @NotNull
    public static String formatNumber(long number, @NotNull Language language) {
        return TextFormatter.groupDigits(number, language.getOrDefault(DIGIT_GROUP_SEPARATOR_KEY, ","));
    }

}
