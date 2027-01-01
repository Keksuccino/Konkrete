package de.keksuccino.persephone.system;

import de.keksuccino.persephone.threading.RefreshingCache;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import oshi.hardware.GlobalMemory;
import oshi.spi.SystemInfoFactory;
import java.time.Duration;

/**
 * The memory (RAM) of the game or server, and the one of the whole computer. Also works on dedicated servers. All sizes are in bytes, all usages go from 0 to 1.
 *
 * <pre>{@code
 * String text = (Memory.getJvmUsed() / Memory.BYTES_PER_MEGABYTE) + " / " + (Memory.getJvmMax() / Memory.BYTES_PER_MEGABYTE) + " MB";
 * }</pre>
 */
public final class Memory {

    public static final long BYTES_PER_MEGABYTE = 1024L * 1024L;

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String KEY = "memory";
    private static final RefreshingCache<String, SystemMemory> SYSTEM_MEMORY = RefreshingCache.<String, SystemMemory>builder("Persephone-SystemMemory", (key, previousMemory) -> measureSystemMemory()).refreshAfter(Duration.ofSeconds(1L)).retryAfter(Duration.ofMinutes(10L)).forgetUnusedAfter(Duration.ofMinutes(1L)).maxEntries(1).onFailure((key, failure) -> LOGGER.warn("[PERSEPHONE] Failed to get the memory of the computer!", failure)).build();

    private Memory() {
    }

    // ---------------------------------------- Java ----------------------------------------

    /**
     * @return How much memory all Java objects need right now, also the ones that nobody uses anymore, but didn't get cleaned up yet. Doesn't include native memory, like textures.
     */
    public static long getJvmUsed() {
        Runtime runtime = Runtime.getRuntime();
        return Math.max(0L, runtime.totalMemory() - runtime.freeMemory());
    }

    /**
     * @return How much memory Java took from the system for its objects.
     */
    public static long getJvmAllocated() {
        return Runtime.getRuntime().totalMemory();
    }

    /**
     * @return How much memory Java can use for its objects, which is the limit that gets set in the launcher.
     */
    public static long getJvmMax() {
        return Runtime.getRuntime().maxMemory();
    }

    /**
     * @return How much of {@link #getJvmMax()} is in use.
     */
    public static double getJvmUsage() {
        return getUsage(getJvmUsed(), getJvmMax());
    }

    // ---------------------------------------- Computer ----------------------------------------

    /**
     * Tells how much memory the computer has. Never blocks, because it gets measured in the background, at most once per second, and only if someone asks for it.
     *
     * @return The size in bytes. 0 until the first measurement is done, so asking only once isn't enough. Also 0 if the system doesn't tell it.
     */
    public static long getSystemTotal() {
        return getSystemMemory().total();
    }

    /**
     * Tells how much memory of the computer all programs together need. {@link #getJvmUsed()} is the one for the game itself. Never blocks, because it gets measured in the background, at most once
     * per second, and only if someone asks for it.
     *
     * @return The size in bytes. Doesn't include memory that the system only uses as cache, because it gets free as soon as a program needs it. 0 until the first measurement is done, so asking only
     * once isn't enough. Also 0 if the system doesn't tell it.
     */
    public static long getSystemUsed() {
        return getSystemMemory().used();
    }

    /**
     * Tells how much of the memory of the computer is in use. {@link #getJvmUsage()} is the one for the game itself. Never blocks, because it gets measured in the background, at most once per
     * second, and only if someone asks for it.
     *
     * @return From 0 (nothing) to 1 (everything). 0 until the first measurement is done, so asking only once isn't enough. Also 0 if the system doesn't tell it.
     */
    public static double getSystemUsage() {
        SystemMemory memory = getSystemMemory();
        return getUsage(memory.used(), memory.total());
    }

    @NotNull
    private static SystemMemory getSystemMemory() {
        SystemMemory memory = SYSTEM_MEMORY.get(KEY);
        return (memory != null) ? memory : SystemMemory.UNKNOWN;
    }

    @NotNull
    private static SystemMemory measureSystemMemory() {
        GlobalMemory memory = SystemMemoryProvider.MEMORY;
        long total = memory.getTotal();
        return new SystemMemory(total, Math.max(0L, total - memory.getAvailable()));
    }

    static double getUsage(long used, long max) {
        return (max > 0L) ? Math.clamp((double) used / (double) max, 0.0D, 1.0D) : 0.0D;
    }

    private record SystemMemory(long total, long used) {

        private static final SystemMemory UNKNOWN = new SystemMemory(0L, 0L);

    }

    /**
     * Only gets loaded in the background, because this takes long. Java's own way to get the free memory would be faster, but it doesn't count memory as free that the system only uses as cache,
     * so the memory would nearly always look full.
     */
    private static final class SystemMemoryProvider {

        private static final GlobalMemory MEMORY = SystemInfoFactory.create().getHardware().getMemory();

    }

}
