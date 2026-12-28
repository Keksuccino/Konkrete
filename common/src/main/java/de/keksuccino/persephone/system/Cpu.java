package de.keksuccino.persephone.system;

import com.sun.management.OperatingSystemMXBean;
import de.keksuccino.persephone.threading.DaemonThreads;
import de.keksuccino.persephone.threading.RefreshingCache;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import oshi.hardware.CentralProcessor;
import oshi.hardware.CentralProcessor.ProcessorIdentifier;
import oshi.spi.SystemInfoFactory;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * The processor of the computer. Also works on dedicated servers. Nothing in here blocks, because everything that takes long happens in the background, and only if someone asks for it.
 *
 * <pre>{@code
 * long percent = Math.round(Cpu.getSystemUsage() * 100.0D);
 * Cpu.loadDetails().thenAccept(details -> LOGGER.info("CPU: {}", details.description()));
 * }</pre>
 */
public final class Cpu {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String KEY = "cpu";
    /**
     * Java measures the usage since the last time it got asked for it. Asking for it multiple times within a few milliseconds only returns nonsense like 0% or 100%, so there has to be some time in between.
     */
    private static final Duration USAGE_INTERVAL = Duration.ofMillis(500L);
    private static final RefreshingCache<String, Usage> USAGE = RefreshingCache.<String, Usage>builder("Persephone-CpuUsage", (key, previousUsage) -> measureUsage()).refreshAfter(USAGE_INTERVAL).maxEntries(1).build();

    private Cpu() {
    }

    /**
     * How much all programs together use the CPU. Gets measured again after half a second, but only if someone asks for it, so the value is the one from the last time if that was longer ago.
     *
     * @return From 0 (nothing) to 1 (all cores are busy). 0 until the first measurement is done, and if the system doesn't tell the usage.
     */
    public static double getSystemUsage() {
        Usage usage = USAGE.get(KEY);
        return (usage != null) ? usage.system() : 0.0D;
    }

    /**
     * How much the game or server uses the CPU, with all of its mods. Works like {@link #getSystemUsage()}, so 1 also means that all cores are busy, not only one of them.
     */
    public static double getJvmUsage() {
        Usage usage = USAGE.get(KEY);
        return (usage != null) ? usage.jvm() : 0.0D;
    }

    /**
     * The first call starts loading the details.
     *
     * @return NULL as long as the details are still loading, which can take a few seconds.
     */
    @Nullable
    public static Details getDetails() {
        return DetailsLoader.DETAILS.getNow(null);
    }

    /**
     * Like {@link #getDetails()}, but for code that has to wait for the details. Never fails.
     */
    @NotNull
    public static CompletableFuture<Details> loadDetails() {
        return DetailsLoader.DETAILS.copy();
    }

    @NotNull
    private static Usage measureUsage() {
        OperatingSystemMXBean system = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
        return new Usage(sanitizeUsage(system.getCpuLoad()), sanitizeUsage(system.getProcessCpuLoad()));
    }

    /**
     * Java returns a negative number or NaN if it doesn't know the usage.
     */
    static double sanitizeUsage(double usage) {
        return (usage > 0.0D) ? Math.min(usage, 1.0D) : 0.0D;
    }

    private record Usage(double system, double jvm) {
    }

    /**
     * @param name          like {@code Apple M4 Pro}. Empty if the system doesn't tell it.
     * @param vendor        like {@code GenuineIntel} or {@code Apple Inc.}. Empty if the system doesn't tell it.
     * @param physicalCores 0 if the system doesn't tell it
     * @param logicalCores  how many threads can run at the same time. {@code Runtime.getRuntime().availableProcessors()} can be lower, because the system can limit it for Java.
     */
    public record Details(@NotNull String name, @NotNull String vendor, int physicalCores, int logicalCores) {

        /**
         * @return The same text that the debug screen shows, like {@code 12x Apple M4 Pro}.
         */
        @NotNull
        public String description() {
            return this.logicalCores + "x " + (this.name.isEmpty() ? "<unknown>" : this.name);
        }

    }

    /**
     * Starts loading as soon as something uses this class for the first time.
     */
    private static final class DetailsLoader {

        private static final CompletableFuture<Details> DETAILS = new CompletableFuture<>();

        static {
            // Has to be a real thread instead of a virtual one, because Windows binds the interface for this to the thread that uses it
            DaemonThreads.start("Persephone-CpuDetails", () -> DETAILS.complete(load()));
        }

        @NotNull
        private static Details load() {
            try {
                CentralProcessor processor = SystemInfoFactory.create().getHardware().getProcessor();
                ProcessorIdentifier identifier = processor.getProcessorIdentifier();
                return new Details(cleanText(identifier.getName()), cleanText(identifier.getVendor()), processor.getPhysicalProcessorCount(), processor.getLogicalProcessorCount());
            } catch (Throwable ex) {
                // Also catches errors, because the native libraries for this don't exist for every system
                LOGGER.warn("[PERSEPHONE] Failed to get information about the CPU!", ex);
                return new Details("", "", 0, Runtime.getRuntime().availableProcessors());
            }
        }

        @NotNull
        private static String cleanText(@Nullable String text) {
            return (text != null) ? text.strip().replaceAll("\\s+", " ") : "";
        }

    }

}
