package de.keksuccino.persephone.system;

import org.jetbrains.annotations.NotNull;
import java.lang.management.ManagementFactory;
import java.time.Duration;

/**
 * The Java that runs the game or server.
 */
public final class JavaRuntime {

    private JavaRuntime() {
    }

    /**
     * @return The full version, like {@code 25.0.1}. For checks, {@code Runtime.version().feature()} is better.
     */
    @NotNull
    public static String getVersion() {
        return System.getProperty("java.version", "");
    }

    /**
     * @return Who made this Java, like {@code Microsoft} or {@code Eclipse Adoptium}.
     */
    @NotNull
    public static String getVendor() {
        return System.getProperty("java.vendor", "");
    }

    /**
     * @return The name of the virtual machine, like {@code OpenJDK 64-Bit Server VM}.
     */
    @NotNull
    public static String getVirtualMachineName() {
        return System.getProperty("java.vm.name", "");
    }

    /**
     * @return How long Java already runs, which is a bit longer than the game itself.
     */
    @NotNull
    public static Duration getUptime() {
        return Duration.ofMillis(ManagementFactory.getRuntimeMXBean().getUptime());
    }

}
