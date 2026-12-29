package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.file.HashAlgorithm;
import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.math.RandomUtils;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.FreshValuesScope;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import de.keksuccino.persephone.placeholder.SimplePlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.Base64Placeholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.CalculatorPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.CompareNumbersPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.CropTextPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.FileInfoPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.FileTextPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.JsonPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.LocalizationPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.NumberBaseConvertPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.NumberPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.ReplaceTextPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.RoundNumberPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.SplitTextPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.StringifyPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.SwitchCasePlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.advanced.TextCasePlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.client.TotalModsPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.other.AbsolutePathPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.other.RandomTextPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.other.UptimePlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.other.WebTextPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.realtime.RealtimeHourPlaceholder;
import de.keksuccino.persephone.placeholder.placeholders.realtime.RealtimePlaceholder;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.system.Cpu;
import de.keksuccino.persephone.system.JavaRuntime;
import de.keksuccino.persephone.system.Memory;
import de.keksuccino.persephone.system.OperatingSystem;
import de.keksuccino.persephone.text.TextCase;
import net.minecraft.SharedConstants;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.file.Files;
import java.util.Calendar;
import java.util.function.UnaryOperator;

/**
 * All placeholders of Persephone that work on the client and on dedicated servers. The ones that need the client are in {@link ClientPlaceholders}.
 *
 * <p>People use all of this in their texts, also the results for invalid parameters, so results can never change. Identifiers and the names of parameters can only change if the old ones become legacy ones, see
 * {@link Placeholder#getLegacyIdentifiers()} and {@link Parameter#getLegacyNames()}. FancyMenu had most of these placeholders before, so its old layouts need them.</p>
 */
public final class Placeholders {

    private static final Parameter MOD_ID = Parameter.builder("modid", ParameterType.LOOKUP).lookup(ParameterLookups.MODS).defaultValue(Persephone.MOD_ID).build();
    private static final Parameter MIN = Parameter.builder("min", ParameterType.INTEGER).defaultValue("1").build();
    private static final Parameter MAX = Parameter.builder("max", ParameterType.INTEGER).defaultValue("30").build();

    // ---------------------------------------- Client ----------------------------------------

    public static final Placeholder MINECRAFT_VERSION = BuiltInPlaceholder.builder("mc_version", Category.SYSTEM, dps -> SharedConstants.getCurrentVersion().name()).legacyIdentifiers("mcversion").build();
    public static final Placeholder MOD_LOADER_VERSION = BuiltInPlaceholder.builder("loader_ver", Category.SYSTEM, dps -> Services.PLATFORM.getLoaderVersion()).legacyIdentifiers("loaderver").build();
    public static final Placeholder MOD_LOADER_NAME = BuiltInPlaceholder.builder("loader_name", Category.SYSTEM, dps -> Services.PLATFORM.getPlatformDisplayName()).legacyIdentifiers("loadername").build();
    public static final Placeholder MOD_VERSION = BuiltInPlaceholder.builder("mod_version", Category.SYSTEM, Placeholders::getModVersion).parameter(MOD_ID).legacyIdentifiers("modversion").build();
    public static final Placeholder LOADED_MODS = BuiltInPlaceholder.builder("loaded_mods", Category.SYSTEM, dps -> Integer.toString(Services.PLATFORM.getLoadedMods().size())).legacyIdentifiers("loadedmods").build();
    public static final Placeholder TOTAL_MODS = new TotalModsPlaceholder();

    // ---------------------------------------- Realtime ----------------------------------------

    public static final Placeholder REALTIME_YEAR = new RealtimePlaceholder("realtime_year", calendar -> Integer.toString(calendar.get(Calendar.YEAR))).withLegacyIdentifiers("realtimeyear");
    public static final Placeholder REALTIME_MONTH = new RealtimePlaceholder("realtime_month", calendar -> RealtimePlaceholder.toTwoDigits(calendar.get(Calendar.MONTH) + 1)).withLegacyIdentifiers("realtimemonth");
    public static final Placeholder REALTIME_DAY = new RealtimePlaceholder("realtime_day", calendar -> RealtimePlaceholder.toTwoDigits(calendar.get(Calendar.DAY_OF_MONTH))).withLegacyIdentifiers("realtimeday");
    public static final Placeholder REALTIME_HOUR = new RealtimeHourPlaceholder();
    public static final Placeholder REALTIME_MINUTE = new RealtimePlaceholder("realtime_minute", calendar -> RealtimePlaceholder.toTwoDigits(calendar.get(Calendar.MINUTE))).withLegacyIdentifiers("realtimeminute");
    public static final Placeholder REALTIME_SECOND = new RealtimePlaceholder("realtime_second", calendar -> RealtimePlaceholder.toTwoDigits(calendar.get(Calendar.SECOND))).withLegacyIdentifiers("realtimesecond");
    public static final Placeholder UNIX_TIMESTAMP = BuiltInPlaceholder.builder("unix_time", Category.REALTIME, dps -> Long.toString(System.currentTimeMillis())).build();

    // ---------------------------------------- Advanced: Text ----------------------------------------

    public static final Placeholder STRINGIFY = new StringifyPlaceholder();
    public static final Placeholder BASE64_ENCODE = Base64Placeholder.encode();
    public static final Placeholder BASE64_DECODE = Base64Placeholder.decode();
    public static final Placeholder LOCALIZATION = new LocalizationPlaceholder();
    public static final Placeholder SPLIT_TEXT = new SplitTextPlaceholder();
    public static final Placeholder TRIM_TEXT = textBuilder("trim_text", Category.ADVANCED, "  some text  ", String::trim).build();
    public static final Placeholder CROP_TEXT = new CropTextPlaceholder();
    public static final Placeholder REPLACE_TEXT = new ReplaceTextPlaceholder();
    public static final Placeholder SWITCH_CASE = new SwitchCasePlaceholder();
    public static final Placeholder UPPERCASE_TEXT = new TextCasePlaceholder("uppercase_text", TextCase.UPPER, "Hello World");
    public static final Placeholder LOWERCASE_TEXT = new TextCasePlaceholder("lowercase_text", TextCase.LOWER, "HELLO WORLD");
    public static final Placeholder TITLE_CASE_TEXT = new TextCasePlaceholder("title_case_text", TextCase.TITLE, "hello world");
    public static final Placeholder SENTENCE_CASE_TEXT = new TextCasePlaceholder("sentence_case_text", TextCase.SENTENCE, "hello world. this is minecraft!");
    public static final Placeholder SNAKE_CASE_TEXT = new TextCasePlaceholder("snake_case_text", TextCase.SNAKE, "Hello World");
    public static final Placeholder KEBAB_CASE_TEXT = new TextCasePlaceholder("kebab_case_text", TextCase.KEBAB, "Hello World");
    public static final Placeholder ALTERNATING_CASE_TEXT = new TextCasePlaceholder("alternating_case_text", TextCase.ALTERNATING, "alternating case");
    public static final Placeholder TOGGLE_CASE_TEXT = new TextCasePlaceholder("toggle_case_text", TextCase.TOGGLE, "Toggle Case");

    // ---------------------------------------- Advanced: Numbers ----------------------------------------

    public static final Placeholder CALCULATOR = new CalculatorPlaceholder();
    public static final Placeholder RANDOM_NUMBER = BuiltInPlaceholder.builder("random_number", Category.ADVANCED, Placeholders::getRandomNumber).parameter(MIN).parameter(MAX).perOccurrence().build();
    public static final Placeholder MAX_NUMBER = new CompareNumbersPlaceholder("max_num", Math::max).withLegacyIdentifiers("maxnum");
    public static final Placeholder MIN_NUMBER = new CompareNumbersPlaceholder("min_num", Math::min).withLegacyIdentifiers("minnum");
    public static final Placeholder ABSOLUTE_NUMBER = new NumberPlaceholder("abs_num", SharedParameters.number("-10"), NumberPlaceholder::getAbsolute).withLegacyIdentifiers("absnum");
    public static final Placeholder NEGATE_NUMBER = new NumberPlaceholder("neg_num", SharedParameters.number("10"), NumberPlaceholder::getNegative).withLegacyIdentifiers("negnum");
    public static final Placeholder MATH_PI = BuiltInPlaceholder.builder("math_pi", Category.ADVANCED, dps -> "" + Math.PI).build();
    public static final Placeholder MATH_SIN = NumberPlaceholder.calculate("math_sin", SharedParameters.angle("35"), Math::sin);
    public static final Placeholder MATH_SINH = NumberPlaceholder.calculate("math_sinh", SharedParameters.number("35"), Math::sinh);
    public static final Placeholder MATH_COS = NumberPlaceholder.calculate("math_cos", SharedParameters.angle("35"), Math::cos);
    public static final Placeholder MATH_COSH = NumberPlaceholder.calculate("math_cosh", SharedParameters.number("35"), Math::cosh);
    public static final Placeholder MATH_TAN = NumberPlaceholder.calculate("math_tan", SharedParameters.angle("35"), Math::tan);
    public static final Placeholder MATH_TANH = NumberPlaceholder.calculate("math_tanh", SharedParameters.number("35"), Math::tanh);
    public static final Placeholder MATH_CEIL = NumberPlaceholder.format("math_ceil", SharedParameters.number("3.14"), number -> MathUtils.formatWholeNumber(Math.ceil(number)));
    public static final Placeholder MATH_FLOOR = NumberPlaceholder.format("math_floor", SharedParameters.number("3.14"), number -> MathUtils.formatWholeNumber(Math.floor(number)));
    public static final Placeholder MATH_ROUND = new RoundNumberPlaceholder();
    public static final Placeholder MATH_SIGN = NumberPlaceholder.format("math_sign", SharedParameters.number("-3.14"), number -> (number > 0.0D) ? "1" : ((number < 0.0D) ? "-1" : "0"));
    public static final Placeholder NUMBER_BASE_CONVERT = new NumberBaseConvertPlaceholder();

    // ---------------------------------------- Advanced: Files ----------------------------------------

    public static final JsonPlaceholder JSON = new JsonPlaceholder();
    public static final FileTextPlaceholder FILE_TEXT = new FileTextPlaceholder();
    public static final FileInfoPlaceholder FILE_SIZE = new FileInfoPlaceholder("file_size", "0", file -> Long.toString(Files.size(file)));
    public static final FileInfoPlaceholder FILE_MD5 = new FileInfoPlaceholder("file_md5", "", HashAlgorithm.MD5::hash);

    // ---------------------------------------- Other ----------------------------------------

    public static final Placeholder PERCENT_RAM = BuiltInPlaceholder.builder("percent_ram", Category.SYSTEM, dps -> Long.toString(Memory.getJvmUsed() * 100L / Memory.getJvmMax())).legacyIdentifiers("percentram").build();
    public static final Placeholder USED_RAM = BuiltInPlaceholder.builder("used_ram", Category.SYSTEM, dps -> Long.toString(Memory.getJvmUsed() / Memory.BYTES_PER_MEGABYTE)).legacyIdentifiers("usedram").build();
    public static final Placeholder MAX_RAM = BuiltInPlaceholder.builder("max_ram", Category.SYSTEM, dps -> Long.toString(Memory.getJvmMax() / Memory.BYTES_PER_MEGABYTE)).legacyIdentifiers("maxram").build();
    public static final RandomTextPlaceholder RANDOM_TEXT = new RandomTextPlaceholder();
    public static final WebTextPlaceholder WEB_TEXT = new WebTextPlaceholder();
    public static final Placeholder ABSOLUTE_PATH = new AbsolutePathPlaceholder();
    public static final Placeholder JVM_CPU_USAGE = BuiltInPlaceholder.builder("jvm_cpu", Category.SYSTEM, dps -> formatCpuUsage(Cpu.getJvmUsage())).legacyIdentifiers("jvmcpu").build();
    public static final Placeholder OS_CPU_USAGE = BuiltInPlaceholder.builder("os_cpu", Category.SYSTEM, dps -> formatCpuUsage(Cpu.getSystemUsage())).legacyIdentifiers("oscpu").build();
    public static final Placeholder CPU_INFO = BuiltInPlaceholder.builder("cpu_info", Category.SYSTEM, dps -> getCpuInfo()).legacyIdentifiers("cpuinfo", "drippy_cpu_info").build();
    public static final Placeholder JAVA_VERSION = BuiltInPlaceholder.builder("java_ver", Category.SYSTEM, dps -> JavaRuntime.getVersion()).legacyIdentifiers("javaver", "drippy_java_version").build();
    public static final Placeholder JVM_NAME = BuiltInPlaceholder.builder("jvm_name", Category.SYSTEM, dps -> JavaRuntime.getVirtualMachineName()).legacyIdentifiers("jvmname", "drippy_java_vm").build();
    public static final Placeholder OS_NAME = BuiltInPlaceholder.builder("os_name", Category.SYSTEM, dps -> OperatingSystem.getSystemName()).legacyIdentifiers("osname", "drippy_operating_system").build();
    public static final Placeholder UPTIME_DURATION = new UptimePlaceholder();
    public static final Placeholder TEXT_CHARACTER_COUNT = textBuilder("text_character_count", Category.ADVANCED, "This is an example text.", text -> Integer.toString(text.length())).build();

    private Placeholders() {
    }

    /**
     * Gets called by Persephone while the game starts, never call this yourself.
     */
    @ApiStatus.Internal
    public static void registerAll() {

        // Client
        register(MINECRAFT_VERSION);
        register(MOD_LOADER_VERSION);
        register(MOD_LOADER_NAME);
        register(MOD_VERSION);
        register(LOADED_MODS);
        register(TOTAL_MODS);

        // Realtime
        register(REALTIME_YEAR);
        register(REALTIME_MONTH);
        register(REALTIME_DAY);
        register(REALTIME_HOUR);
        register(REALTIME_MINUTE);
        register(REALTIME_SECOND);
        register(UNIX_TIMESTAMP);

        // Advanced: Text
        register(STRINGIFY);
        register(BASE64_ENCODE);
        register(BASE64_DECODE);
        register(LOCALIZATION);
        register(SPLIT_TEXT);
        register(TRIM_TEXT);
        register(CROP_TEXT);
        register(REPLACE_TEXT);
        register(SWITCH_CASE);
        register(UPPERCASE_TEXT);
        register(LOWERCASE_TEXT);
        register(TITLE_CASE_TEXT);
        register(SENTENCE_CASE_TEXT);
        register(SNAKE_CASE_TEXT);
        register(KEBAB_CASE_TEXT);
        register(ALTERNATING_CASE_TEXT);
        register(TOGGLE_CASE_TEXT);

        // Advanced: Numbers
        register(CALCULATOR);
        register(RANDOM_NUMBER);
        register(MAX_NUMBER);
        register(MIN_NUMBER);
        register(ABSOLUTE_NUMBER);
        register(NEGATE_NUMBER);
        register(MATH_PI);
        register(MATH_SIN);
        register(MATH_SINH);
        register(MATH_COS);
        register(MATH_COSH);
        register(MATH_TAN);
        register(MATH_TANH);
        register(MATH_CEIL);
        register(MATH_FLOOR);
        register(MATH_ROUND);
        register(MATH_SIGN);
        register(NUMBER_BASE_CONVERT);

        // Advanced: Files
        register(JSON);
        register(FILE_TEXT);
        register(FILE_SIZE);
        register(FILE_MD5);

        // Other
        register(PERCENT_RAM);
        register(USED_RAM);
        register(MAX_RAM);
        register(RANDOM_TEXT);
        register(WEB_TEXT);
        register(ABSOLUTE_PATH);
        register(JVM_CPU_USAGE);
        register(OS_CPU_USAGE);
        register(CPU_INFO);
        register(JAVA_VERSION);
        register(JVM_NAME);
        register(OS_NAME);
        register(UPTIME_DURATION);
        register(TEXT_CHARACTER_COUNT);

        // Has to stay in its own class, because dedicated servers crash as soon as they load classes of the client
        if (Services.PLATFORM.isOnClient()) ClientPlaceholders.registerAll();

    }

    private static void register(@NotNull Placeholder placeholder) {
        PlaceholderRegistry.register(Persephone.MOD_ID, placeholder);
    }

    /**
     * Makes all placeholders load their files and web content again, for example after files got replaced, or because the user wants to reload everything. Until that is done, they return the same as
     * while loading for the first time, which is an empty text for most of them.
     */
    public static void clearLoadedContent() {
        JSON.clearLoadedContent();
        FILE_TEXT.clearLoadedContent();
        FILE_SIZE.clearLoadedContent();
        FILE_MD5.clearLoadedContent();
        RANDOM_TEXT.clearLoadedContent();
        WEB_TEXT.clearLoadedContent();
    }

    // ---------------------------------------- Values ----------------------------------------

    @NotNull
    private static SimplePlaceholder.Builder textBuilder(@NotNull String id, @NotNull Category category, @NotNull String defaultText, @NotNull UnaryOperator<String> function) {
        return BuiltInPlaceholder.builder(id, category, dps -> {
            String text = dps.getValue("text");
            return (text != null) ? function.apply(text) : null;
        }).parameter(SharedParameters.text(defaultText));
    }

    @Nullable
    private static String getModVersion(@NotNull DeserializedPlaceholderString dps) {
        String modId = dps.getValue(MOD_ID);
        return (modId != null) ? Services.PLATFORM.getModVersion(modId) : null;
    }

    @Nullable
    private static String getRandomNumber(@NotNull DeserializedPlaceholderString dps) {
        Integer first = dps.tryGetInt(MIN);
        Integer second = dps.tryGetInt(MAX);
        if ((first == null) || (second == null)) return null;
        return Integer.toString(RandomUtils.randomInt(Math.min(first, second), Math.max(first, second)));
    }

    @NotNull
    private static String formatCpuUsage(double usage) {
        return Double.toString(MathUtils.round(usage * 100.0D, 1));
    }

    /**
     * Loading the details can take a few seconds, so there only is an empty text until then. Scripts wait for them, because they often only ask once.
     */
    @NotNull
    private static String getCpuInfo() {
        Cpu.Details details = FreshValuesScope.isActive() ? Cpu.loadDetails().join() : Cpu.getDetails();
        if (details == null) return "";
        return details.name().isEmpty() ? "<unknown>" : details.description();
    }

}
