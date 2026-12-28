package de.keksuccino.persephone.system;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(30)
class SystemInfoTest {

    @Test
    void detectsOperatingSystems() {
        assertEquals(OperatingSystem.WINDOWS, OperatingSystem.detect("Windows 11"));
        assertEquals(OperatingSystem.MACOS, OperatingSystem.detect("Mac OS X"));
        assertEquals(OperatingSystem.MACOS, OperatingSystem.detect("Darwin"));
        assertEquals(OperatingSystem.LINUX, OperatingSystem.detect("Linux"));
        assertEquals(OperatingSystem.OTHER, OperatingSystem.detect("FreeBSD"));
        assertEquals(OperatingSystem.OTHER, OperatingSystem.detect(""));
    }

    @Test
    void usagesAlwaysAreBetweenZeroAndOne() {
        assertEquals(0.5D, Cpu.sanitizeUsage(0.5D));
        assertEquals(0.0D, Cpu.sanitizeUsage(-1.0D));
        assertEquals(0.0D, Cpu.sanitizeUsage(Double.NaN));
        assertEquals(1.0D, Cpu.sanitizeUsage(1.01D));
        assertEquals(0.25D, Memory.getUsage(256L, 1024L));
        assertEquals(1.0D, Memory.getUsage(2048L, 1024L));
        assertEquals(0.0D, Memory.getUsage(256L, 0L));
    }

    @Test
    void cpuDetailsNeverFail() {
        Cpu.Details details = Cpu.loadDetails().join();
        assertTrue(details.logicalCores() > 0);
        assertEquals(details, Cpu.getDetails());
    }

}
