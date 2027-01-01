package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.condition.NumberComparison;
import de.keksuccino.persephone.condition.conditions.general.FileExistsCondition;
import de.keksuccino.persephone.condition.conditions.general.OncePerSessionCondition;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.system.OperatingSystem;
import de.keksuccino.persephone.text.FormattingCodes;
import de.keksuccino.persephone.web.InternetStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Conditions about the game, its files and the computer, and for comparing texts and numbers.
 */
final class GeneralConditions {

    static final OncePerSessionCondition ONCE_PER_SESSION = new OncePerSessionCondition();

    private static final Parameter TEXT_MODE = Parameter.builder("mode", ParameterType.CHOICE).option("equals").option("contains").option("starts_with", "starts-with").option("ends_with", "ends-with").defaultValue("equals").build();
    private static final Parameter TEXT = Parameter.builder("text", ParameterType.TEXT).defaultValue("Hello").build();
    private static final Parameter COMPARED_TEXT = Parameter.builder("compare_with", ParameterType.TEXT).defaultValue("Hello").build();
    private static final Parameter NUMBER = Parameter.builder("number", ParameterType.DECIMAL).defaultValue("10").build();
    private static final Parameter COMPARED_NUMBER = Parameter.builder("compare_with", ParameterType.DECIMAL).defaultValue("10").build();
    private static final Parameter MODS = Parameter.builder("mods", ParameterType.LOOKUP).list().lookup(ParameterLookups.MODS).defaultValue("minecraft").example("sodium, iris").build();
    private static final Parameter LANGUAGE = Parameter.builder("language", ParameterType.LOOKUP).lookup(ParameterLookups.LANGUAGES).defaultValue("en_us").build();

    private GeneralConditions() {
    }

    static void registerAll() {

        // Comparing
        BuiltInCondition.register(BuiltInCondition.builder("is_text", Category.ADVANCED, Availability.EVERYWHERE, (values, context) -> compareTexts(values)).parameter(TEXT_MODE).parameter(TEXT).parameter(COMPARED_TEXT).legacyIdentifiers("fancymenu_visibility_requirement_is_text").build());
        BuiltInCondition.register(BuiltInCondition.builder("is_number", Category.ADVANCED, Availability.EVERYWHERE, (values, context) -> compareNumbers(values)).parameter(NumberComparison.MODE).parameter(NUMBER).parameter(COMPARED_NUMBER).legacyIdentifiers("fancymenu_visibility_requirement_is_number").build());

        // Game
        BuiltInCondition.register(ONCE_PER_SESSION);
        BuiltInCondition.register(BuiltInCondition.builder("is_mod_loaded", Category.SYSTEM, Availability.EVERYWHERE, (values, context) -> areModsLoaded(values, id -> Services.PLATFORM.isModLoaded(id))).parameter(MODS).legacyIdentifiers("fancymenu_loading_requirement_is_mod_loaded").build());
        BuiltInCondition.register(BuiltInCondition.builder("is_language", Category.SYSTEM, Availability.EVERYWHERE, GeneralConditions::isLanguage).parameter(LANGUAGE).legacyIdentifiers("fancymenu_loading_requirement_is_language").build());

        // Computer
        BuiltInCondition.register(new FileExistsCondition().withLegacyIdentifiers("fancymenu_loading_requirement_file_exists"));
        BuiltInCondition.register(BuiltInCondition.builder("is_internet_connection_available", Category.NETWORK, Availability.EVERYWHERE, (values, context) -> InternetStatus.isAvailable()).build());
        BuiltInCondition.register(BuiltInCondition.builder("is_os_windows", Category.SYSTEM, Availability.EVERYWHERE, (values, context) -> OperatingSystem.isWindows()).legacyIdentifiers("fancymenu_loading_requirement_is_os_windows").build());
        BuiltInCondition.register(BuiltInCondition.builder("is_os_macos", Category.SYSTEM, Availability.EVERYWHERE, (values, context) -> OperatingSystem.isMacOS()).legacyIdentifiers("fancymenu_loading_requirement_is_os_macos").build());
        BuiltInCondition.register(BuiltInCondition.builder("is_os_linux", Category.SYSTEM, Availability.EVERYWHERE, (values, context) -> OperatingSystem.isLinux()).legacyIdentifiers("fancymenu_loading_requirement_is_os_linux").build());

    }

    private static boolean compareTexts(@NotNull ParameterValues values) {
        String mode = values.getValidChoice(TEXT_MODE);
        if (mode == null) return false;
        // Placeholders can return codes with both prefixes, and people can only type the ones with "&"
        String text = FormattingCodes.toAmpersands(values.getString(TEXT));
        String comparedText = FormattingCodes.toAmpersands(values.getString(COMPARED_TEXT));
        return switch (mode) {
            case "contains" -> text.contains(comparedText);
            case "starts_with" -> text.startsWith(comparedText);
            case "ends_with" -> text.endsWith(comparedText);
            default -> text.equals(comparedText);
        };
    }

    private static boolean compareNumbers(@NotNull ParameterValues values) {
        Double number = values.getValidDouble(NUMBER);
        return (number != null) && NumberComparison.compare(values, number, COMPARED_NUMBER);
    }

    static boolean areModsLoaded(@NotNull ParameterValues values, @NotNull Predicate<String> loadedCheck) {
        List<String> ids = values.getStrings(MODS);
        for (String id : ids) {
            // The IDs of mods never have upper case letters, but people often write them like the name
            if (!loadedCheck.test(id.toLowerCase(Locale.ROOT))) return false;
        }
        return !ids.isEmpty();
    }

    private static boolean isLanguage(@NotNull ParameterValues values, @NotNull ConditionContext context) {
        String language = getLanguage(context);
        return (language != null) && language.equalsIgnoreCase(values.getString(LANGUAGE).strip());
    }

    /**
     * Works in every thread, because languages are single values that only get replaced as a whole.
     *
     * @return For players of a server, the language that their game told the server. NULL if there is none, because servers themselves have no language.
     */
    @Nullable
    private static String getLanguage(@NotNull ConditionContext context) {
        if (context.isClientSide()) return ClientState.getLanguage();
        return (context.getPlayer() instanceof ServerPlayer player) ? player.clientInformation().language() : null;
    }

    /**
     * Its own class, so dedicated servers never load classes of the client.
     */
    private static final class ClientState {

        @NotNull
        private static String getLanguage() {
            return Minecraft.getInstance().options.languageCode;
        }

    }

}
