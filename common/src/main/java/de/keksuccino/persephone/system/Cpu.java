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
 * // Has to run regularly, for example in every frame, because the very first call always returns 0
 * long percent = Math.round(Cpu.getSystemUsage() * 100.0D);
 *
 * // Only has to run once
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
    private static final Duration FORGET_USAGE_AFTER = Duration.ofMinutes(1L);
    private static final RefreshingCache<String, Usage> USAGE = RefreshingCache.<String, Usage>builder("Persephone-CpuUsage", (key, previousUsage) -> measureUsage()).refreshAfter(USAGE_INTERVAL).forgetUnusedAfter(FORGET_USAGE_AFTER).maxEntries(1).build();

    private Cpu() {
    }

    /**
     * Tells how much all programs together use the CPU. Never blocks.
     *
     * <p><b>Call this regularly, for example in every frame or once per second.</b> Every call returns the result of the last measurement, and starts a new one in the background if that is older
     * than half a second. So the very first call always returns 0, and the first one after more than a minute without a call too.</p>
     *
     * @return From 0 (nothing) to 1 (all cores are busy). Also 0 for the first calls, because Java can need two measurements until it knows the usage, and if the system doesn't tell it.
     */
    public static double getSystemUsage() {
        Usage usage = USAGE.get(KEY);
        return (usage != null) ? usage.system() : 0.0D;
    }

    /**
     * Tells how much the game or server uses the CPU, with all of its mods. Never blocks. Also has to get called regularly, because every call returns the result of the last measurement and the
     * very first one always returns 0, see {@link #getSystemUsage()}.
     *
     * @return From 0 (nothing) to 1, which means that the game keeps all cores busy, not only one of them. Also 0 for the first calls, because Java can need two measurements until it knows the usage,
     * and if the system doesn't tell it.
     */
    public static double getJvmUsage() {
        Usage usage = USAGE.get(KEY);
        return (usage != null) ? usage.jvm() : 0.0D;
    }

    /**
     * Gets the name, vendor and number of cores of the CPU. Never blocks, so call it again, for example in every frame, until the details are there. {@link #loadDetails()} is for code that only
     * runs once.
     *
     * @return NULL as long as the details are still loading, which can take a few seconds. The first call starts that.
     */
    @Nullable
    public static Details getDetails() {
        return DetailsLoader.DETAILS.getNow(null);
    }

    /**
     * Loads the name, vendor and number of cores of the CPU in the background. For code that has to wait for the details, instead of asking for them in every frame with {@link #getDetails()}.
     *
     * @return Completes in a background thread, which can take a few seconds. Use methods like {@code thenAcceptAsync} with {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} to
     * continue in the main thread. Never fails, but the name and vendor can be empty and the number of physical cores can be 0 if the system doesn't tell them.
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
