package de.keksuccino.persephone.media.video.decoder.pixel;

import de.keksuccino.persephone.system.OperatingSystem;

/**
 * The kind of processor that the kernels run on. Some kernels exist in two versions with the same results: calculations with several pixels in one {@code long}, and long loops that the C2 compiler of HotSpot turns
 * into SIMD code. Which one is faster can depend on the processor. The kernel that has both versions decides that with this constant, and its comment has the measured numbers.
 */
public final class ProcessorType {

    /**
     * If Java was made for x86 with 64 bits, so for nearly all PCs. Everything else is ARM in practice, like new Macs. Windows and Linux call it {@code amd64}, macOS calls it {@code x86_64}.
     */
    public static final boolean IS_X86 = isX86(OperatingSystem.getArchitecture());

    private ProcessorType() {
    }

    private static boolean isX86(String architecture) {
        return architecture.equals("amd64") || architecture.equals("x86_64");
    }

}
