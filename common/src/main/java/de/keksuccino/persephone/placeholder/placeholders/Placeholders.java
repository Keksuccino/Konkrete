package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.file.HashAlgorithm;
import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.math.RandomUtils;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.FreshValuesScope;
import de.keksuccino.persephone.placeholder.Placeholder;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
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
 * <p>People use the identifiers, value names and results in their texts, so none of them can ever change, also not the results for invalid values.</p>
 */
public final class Placeholders {

    // ---------------------------------------- Client ----------------------------------------

    public static final Placeholder MINECRAFT_VERSION = BuiltInPlaceholder.builder("mcversion", PlaceholderCategory.CLIENT, dps -> SharedConstants.getCurrentVersion().name()).build();
    public static final Placeholder MOD_LOADER_VERSION = BuiltInPlaceholder.builder("loaderver", PlaceholderCategory.CLIENT, dps -> Services.PLATFORM.getLoaderVersion()).build();
    public static final Placeholder MOD_LOADER_NAME = BuiltInPlaceholder.builder("loadername", PlaceholderCategory.CLIENT, dps -> Services.PLATFORM.getPlatformDisplayName()).build();
    public static final Placeholder MOD_VERSION = BuiltInPlaceholder.builder("modversion", PlaceholderCategory.CLIENT, Placeholders::getModVersion).value("modid", "some_mod_id").build();
    public static final Placeholder LOADED_MODS = BuiltInPlaceholder.builder("loadedmods", PlaceholderCategory.CLIENT, dps -> Integer.toString(Services.PLATFORM.getLoadedMods().size())).build();
    public static final Placeholder TOTAL_MODS = new TotalModsPlaceholder();

    // ---------------------------------------- Realtime ----------------------------------------

    public static final Placeholder REALTIME_YEAR = new RealtimePlaceholder("realtimeyear", calendar -> Integer.toString(calendar.get(Calendar.YEAR)));
    public static final Placeholder REALTIME_MONTH = new RealtimePlaceholder("realtimemonth", calendar -> RealtimePlaceholder.toTwoDigits(calendar.get(Calendar.MONTH) + 1));
    public static final Placeholder REALTIME_DAY = new RealtimePlaceholder("realtimeday", calendar -> RealtimePlaceholder.toTwoDigits(calendar.get(Calendar.DAY_OF_MONTH)));
    public static final Placeholder REALTIME_HOUR = new RealtimeHourPlaceholder();
    public static final Placeholder REALTIME_MINUTE = new RealtimePlaceholder("realtimeminute", calendar -> RealtimePlaceholder.toTwoDigits(calendar.get(Calendar.MINUTE)));
    public static final Placeholder REALTIME_SECOND = new RealtimePlaceholder("realtimesecond", calendar -> RealtimePlaceholder.toTwoDigits(calendar.get(Calendar.SECOND)));
    public static final Placeholder UNIX_TIMESTAMP = BuiltInPlaceholder.builder("unix_time", PlaceholderCategory.REALTIME, dps -> Long.toString(System.currentTimeMillis())).build();

    // ---------------------------------------- Advanced: Text ----------------------------------------

    public static final Placeholder STRINGIFY = new StringifyPlaceholder();
    public static final Placeholder BASE64_ENCODE = Base64Placeholder.encode();
    public static final Placeholder BASE64_DECODE = Base64Placeholder.decode();
    public static final Placeholder LOCALIZATION = new LocalizationPlaceholder();
    public static final Placeholder SPLIT_TEXT = new SplitTextPlaceholder();
    public static final Placeholder TRIM_TEXT = textBuilder("trim_text", PlaceholderCategory.ADVANCED, "  some text  ", String::trim).build();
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
    public static final Placeholder RANDOM_NUMBER = BuiltInPlaceholder.builder("random_number", PlaceholderCategory.ADVANCED, Placeholders::getRandomNumber).value("min", "1").value("max", "30").perOccurrence().build();
    public static final Placeholder MAX_NUMBER = new CompareNumbersPlaceholder("maxnum", Math::max);
    public static final Placeholder MIN_NUMBER = new CompareNumbersPlaceholder("minnum", Math::min);
    public static final Placeholder ABSOLUTE_NUMBER = new NumberPlaceholder("absnum", "num", "-10", NumberPlaceholder::getAbsolute);
    public static final Placeholder NEGATE_NUMBER = new NumberPlaceholder("negnum", "num", "10", NumberPlaceholder::getNegative);
    public static final Placeholder MATH_PI = BuiltInPlaceholder.builder("math_pi", PlaceholderCategory.ADVANCED, dps -> "" + Math.PI).build();
    public static final Placeholder MATH_SIN = NumberPlaceholder.calculate("math_sin", "angle", "35", Math::sin);
    public static final Placeholder MATH_SINH = NumberPlaceholder.calculate("math_sinh", "num", "35", Math::sinh);
    public static final Placeholder MATH_COS = NumberPlaceholder.calculate("math_cos", "angle", "35", Math::cos);
    public static final Placeholder MATH_COSH = NumberPlaceholder.calculate("math_cosh", "num", "35", Math::cosh);
    public static final Placeholder MATH_TAN = NumberPlaceholder.calculate("math_tan", "angle", "35", Math::tan);
    public static final Placeholder MATH_TANH = NumberPlaceholder.calculate("math_tanh", "num", "35", Math::tanh);
    public static final Placeholder MATH_CEIL = NumberPlaceholder.format("math_ceil", "num", "3.14", number -> MathUtils.formatWholeNumber(Math.ceil(number)));
    public static final Placeholder MATH_FLOOR = NumberPlaceholder.format("math_floor", "num", "3.14", number -> MathUtils.formatWholeNumber(Math.floor(number)));
    public static final Placeholder MATH_ROUND = new RoundNumberPlaceholder();
    public static final Placeholder MATH_SIGN = NumberPlaceholder.format("math_sign", "num", "-3.14", number -> (number > 0.0D) ? "1" : ((number < 0.0D) ? "-1" : "0"));
    public static final Placeholder NUMBER_BASE_CONVERT = new NumberBaseConvertPlaceholder();

    // ---------------------------------------- Advanced: Files ----------------------------------------

    public static final JsonPlaceholder JSON = new JsonPlaceholder();
    public static final FileTextPlaceholder FILE_TEXT = new FileTextPlaceholder();
    public static final FileInfoPlaceholder FILE_SIZE = new FileInfoPlaceholder("file_size", "0", file -> Long.toString(Files.size(file)));
    public static final FileInfoPlaceholder FILE_MD5 = new FileInfoPlaceholder("file_md5", "", HashAlgorithm.MD5::hash);

    // ---------------------------------------- Other ----------------------------------------

    public static final Placeholder PERCENT_RAM = BuiltInPlaceholder.builder("percentram", PlaceholderCategory.OTHER, dps -> Long.toString(Memory.getJvmUsed() * 100L / Memory.getJvmMax())).build();
    public static final Placeholder USED_RAM = BuiltInPlaceholder.builder("usedram", PlaceholderCategory.OTHER, dps -> Long.toString(Memory.getJvmUsed() / Memory.BYTES_PER_MEGABYTE)).build();
    public static final Placeholder MAX_RAM = BuiltInPlaceholder.builder("maxram", PlaceholderCategory.OTHER, dps -> Long.toString(Memory.getJvmMax() / Memory.BYTES_PER_MEGABYTE)).build();
    public static final RandomTextPlaceholder RANDOM_TEXT = new RandomTextPlaceholder();
    public static final WebTextPlaceholder WEB_TEXT = new WebTextPlaceholder();
    public static final Placeholder ABSOLUTE_PATH = new AbsolutePathPlaceholder();
    public static final Placeholder JVM_CPU_USAGE = BuiltInPlaceholder.builder("jvmcpu", PlaceholderCategory.OTHER, dps -> formatCpuUsage(Cpu.getJvmUsage())).build();
    public static final Placeholder OS_CPU_USAGE = BuiltInPlaceholder.builder("oscpu", PlaceholderCategory.OTHER, dps -> formatCpuUsage(Cpu.getSystemUsage())).build();
    public static final Placeholder CPU_INFO = BuiltInPlaceholder.builder("cpuinfo", PlaceholderCategory.OTHER, dps -> getCpuInfo()).alternativeIdentifier("drippy_cpu_info").build();
    public static final Placeholder JAVA_VERSION = BuiltInPlaceholder.builder("javaver", PlaceholderCategory.OTHER, dps -> JavaRuntime.getVersion()).alternativeIdentifier("drippy_java_version").build();
    public static final Placeholder JVM_NAME = BuiltInPlaceholder.builder("jvmname", PlaceholderCategory.OTHER, dps -> JavaRuntime.getVirtualMachineName()).alternativeIdentifier("drippy_java_vm").build();
    public static final Placeholder OS_NAME = BuiltInPlaceholder.builder("osname", PlaceholderCategory.OTHER, dps -> OperatingSystem.getSystemName()).alternativeIdentifier("drippy_operating_system").build();
    public static final Placeholder UPTIME_DURATION = new UptimePlaceholder();
    public static final Placeholder TEXT_CHARACTER_COUNT = textBuilder("text_character_count", PlaceholderCategory.OTHER, "This is an example text.", text -> Integer.toString(text.length())).build();

    private Placeholders() {
    }

    /**
     * Gets called by Persephone while the game starts, never call this yourself.
     */
    @ApiStatus.Internal
    public static void registerAll() {

        // Client
        PlaceholderRegistry.register(MINECRAFT_VERSION);
        PlaceholderRegistry.register(MOD_LOADER_VERSION);
        PlaceholderRegistry.register(MOD_LOADER_NAME);
        PlaceholderRegistry.register(MOD_VERSION);
        PlaceholderRegistry.register(LOADED_MODS);
        PlaceholderRegistry.register(TOTAL_MODS);

        // Realtime
        PlaceholderRegistry.register(REALTIME_YEAR);
        PlaceholderRegistry.register(REALTIME_MONTH);
        PlaceholderRegistry.register(REALTIME_DAY);
        PlaceholderRegistry.register(REALTIME_HOUR);
        PlaceholderRegistry.register(REALTIME_MINUTE);
        PlaceholderRegistry.register(REALTIME_SECOND);
        PlaceholderRegistry.register(UNIX_TIMESTAMP);

        // Advanced: Text
        PlaceholderRegistry.register(STRINGIFY);
        PlaceholderRegistry.register(BASE64_ENCODE);
        PlaceholderRegistry.register(BASE64_DECODE);
        PlaceholderRegistry.register(LOCALIZATION);
        PlaceholderRegistry.register(SPLIT_TEXT);
        PlaceholderRegistry.register(TRIM_TEXT);
        PlaceholderRegistry.register(CROP_TEXT);
        PlaceholderRegistry.register(REPLACE_TEXT);
        PlaceholderRegistry.register(SWITCH_CASE);
        PlaceholderRegistry.register(UPPERCASE_TEXT);
        PlaceholderRegistry.register(LOWERCASE_TEXT);
        PlaceholderRegistry.register(TITLE_CASE_TEXT);
        PlaceholderRegistry.register(SENTENCE_CASE_TEXT);
        PlaceholderRegistry.register(SNAKE_CASE_TEXT);
        PlaceholderRegistry.register(KEBAB_CASE_TEXT);
        PlaceholderRegistry.register(ALTERNATING_CASE_TEXT);
        PlaceholderRegistry.register(TOGGLE_CASE_TEXT);

        // Advanced: Numbers
        PlaceholderRegistry.register(CALCULATOR);
        PlaceholderRegistry.register(RANDOM_NUMBER);
        PlaceholderRegistry.register(MAX_NUMBER);
        PlaceholderRegistry.register(MIN_NUMBER);
        PlaceholderRegistry.register(ABSOLUTE_NUMBER);
        PlaceholderRegistry.register(NEGATE_NUMBER);
        PlaceholderRegistry.register(MATH_PI);
        PlaceholderRegistry.register(MATH_SIN);
        PlaceholderRegistry.register(MATH_SINH);
        PlaceholderRegistry.register(MATH_COS);
        PlaceholderRegistry.register(MATH_COSH);
        PlaceholderRegistry.register(MATH_TAN);
        PlaceholderRegistry.register(MATH_TANH);
        PlaceholderRegistry.register(MATH_CEIL);
        PlaceholderRegistry.register(MATH_FLOOR);
        PlaceholderRegistry.register(MATH_ROUND);
        PlaceholderRegistry.register(MATH_SIGN);
        PlaceholderRegistry.register(NUMBER_BASE_CONVERT);

        // Advanced: Files
        PlaceholderRegistry.register(JSON);
        PlaceholderRegistry.register(FILE_TEXT);
        PlaceholderRegistry.register(FILE_SIZE);
        PlaceholderRegistry.register(FILE_MD5);

        // Other
        PlaceholderRegistry.register(PERCENT_RAM);
        PlaceholderRegistry.register(USED_RAM);
        PlaceholderRegistry.register(MAX_RAM);
        PlaceholderRegistry.register(RANDOM_TEXT);
        PlaceholderRegistry.register(WEB_TEXT);
        PlaceholderRegistry.register(ABSOLUTE_PATH);
        PlaceholderRegistry.register(JVM_CPU_USAGE);
        PlaceholderRegistry.register(OS_CPU_USAGE);
        PlaceholderRegistry.register(CPU_INFO);
        PlaceholderRegistry.register(JAVA_VERSION);
        PlaceholderRegistry.register(JVM_NAME);
        PlaceholderRegistry.register(OS_NAME);
        PlaceholderRegistry.register(UPTIME_DURATION);
        PlaceholderRegistry.register(TEXT_CHARACTER_COUNT);

        // Has to stay in its own class, because dedicated servers crash as soon as they load classes of the client
        if (Services.PLATFORM.isOnClient()) ClientPlaceholders.registerAll();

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
    private static SimplePlaceholder.Builder textBuilder(@NotNull String id, @NotNull PlaceholderCategory category, @NotNull String example, @NotNull UnaryOperator<String> function) {
        return BuiltInPlaceholder.builder(id, category, dps -> {
            String text = dps.getValue("text");
            return (text != null) ? function.apply(text) : null;
        }).value("text", example);
    }

    @Nullable
    private static String getModVersion(@NotNull DeserializedPlaceholderString dps) {
        String modId = dps.getValue("modid");
        return (modId != null) ? Services.PLATFORM.getModVersion(modId) : null;
    }

    @Nullable
    private static String getRandomNumber(@NotNull DeserializedPlaceholderString dps) {
        String min = dps.getValue("min");
        String max = dps.getValue("max");
        if (!MathUtils.isInteger(min) || !MathUtils.isInteger(max)) return null;
        int first = Integer.parseInt(min);
        int second = Integer.parseInt(max);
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
