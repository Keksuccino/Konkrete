package de.keksuccino.persephone.hud.weave;

import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;

/**
 * All types that can draw something, which are the graphics object of Minecraft and everything that contains it, like the events of NeoForge and the own graphics objects of some libraries. A method that
 * has one of them as parameter can draw.
 */
final class GraphicsTypes {

    static final String GRAPHICS = "net/minecraft/client/gui/GuiGraphicsExtractor";
    private static final String RENDER_STATE = "net/minecraft/client/renderer/state/gui/GuiRenderState";
    private static final Set<String> EVENTS = Set.of("net/neoforged/neoforge/client/event/RenderHudEvent", "net/neoforged/neoforge/client/event/RenderHudLayerEvent", "net/neoforged/neoforge/client/event/CustomizeHudOverlayEvent");

    /** Internal names. Nested classes of these count too, because the events have one for every moment. */
    private final Set<String> types = new HashSet<>();
    /** These can't draw, but {@link #isMentionedIn} has to find them too. */
    private final Set<String> searchedTypes = new HashSet<>();
    /** The hash codes of the names, to find them in class files without creating strings. */
    private int[] hashes = new int[0];

    GraphicsTypes() {
        this.types.add(GRAPHICS);
        this.types.add(RENDER_STATE);
        this.types.addAll(EVENTS);
        this.updateHashes();
    }

    /**
     * @param wrappers internal names of classes that contain the graphics object, see {@link GraphicsWrapperScan}
     */
    void addAll(@NotNull Collection<String> wrappers) {
        this.types.addAll(wrappers);
        this.updateHashes();
    }

    /**
     * @param internalNames classes whose methods can draw even if they never mention the graphics object, because their HUD file says so
     */
    void addSearchedTypes(@NotNull Collection<String> internalNames) {
        this.searchedTypes.addAll(internalNames);
        this.updateHashes();
    }

    private void updateHashes() {
        this.hashes = Stream.concat(this.types.stream(), this.searchedTypes.stream()).mapToInt(String::hashCode).sorted().toArray();
    }

    boolean contains(@NotNull String internalName) {
        if (this.types.contains(internalName)) return true;
        int nested = internalName.indexOf('$');
        return (nested > 0) && this.types.contains(internalName.substring(0, nested));
    }

    /**
     * True if one of the parameters can draw. The return type doesn't count, because a method that only returns the graphics object draws nothing.
     */
    boolean isParameterOf(@NotNull String methodDescriptor) {
        int end = methodDescriptor.indexOf(')');
        for (int i = 1; i < end; i++) {
            if (methodDescriptor.charAt(i) != 'L') continue;
            int nameEnd = methodDescriptor.indexOf(';', i);
            if (this.contains(methodDescriptor.substring(i + 1, nameEnd))) return true;
            i = nameEnd;
        }
        return false;
    }

    /**
     * True if the instruction calls a method that can draw.
     */
    boolean isDrawCall(@NotNull AbstractInsnNode instruction) {
        if (!(instruction instanceof MethodInsnNode call) || call.name.equals("<init>")) return false;
        // Methods of the graphics object that return something are getters
        return ((call.getOpcode() != Opcodes.INVOKESTATIC) && call.desc.endsWith(")V") && this.contains(call.owner)) || this.isParameterOf(call.desc);
    }

    // ---------------------------------------- Class files ----------------------------------------

    /**
     * Checks if a class file mentions one of the types or extends one of the searched ones. Gets called for every class of every mod, so this only looks at the names in its constant pool once.
     */
    boolean isMentionedIn(@NotNull byte[] classFile) {
        int count = readUnsignedShort(classFile, 8);
        int offset = 10;
        for (int i = 1; i < count; i++) {
            int tag = classFile[offset];
            switch (tag) {
                case 1 -> {
                    int length = readUnsignedShort(classFile, offset + 1);
                    if (this.hasType(classFile, offset + 3, length)) return true;
                    offset += 3 + length;
                }
                case 3, 4, 9, 10, 11, 12, 17, 18 -> offset += 5;
                case 5, 6 -> {
                    offset += 9;
                    i++;
                }
                case 7, 8, 16, 19, 20 -> offset += 3;
                case 15 -> offset += 4;
                // A new kind of constant that this doesn't know yet, so better check the class completely
                default -> {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The text is the name of a class, or a descriptor, which has the names between an L and a semicolon. Everything else never matches.
     */
    private boolean hasType(@NotNull byte[] bytes, int start, int length) {
        int end = start + length;
        boolean descriptor = (length > 0) && ((bytes[start] == '(') || (bytes[end - 1] == ';'));
        int nameStart = descriptor ? -1 : start;
        int hash = 0;
        for (int i = start; i < end; i++) {
            byte b = bytes[i];
            if (nameStart < 0) {
                if (b != 'L') continue;
                nameStart = i + 1;
                hash = 0;
            } else if (b == ';') {
                if (this.isType(bytes, nameStart, i, hash)) return true;
                nameStart = -1;
            } else {
                // Everything before the dollar sign is the name of the outer class
                if ((b == '$') && this.isType(bytes, nameStart, i, hash)) return true;
                hash = (31 * hash) + b;
            }
        }
        return !descriptor && this.isType(bytes, start, end, hash);
    }

    private boolean isType(@NotNull byte[] bytes, int start, int end, int hash) {
        if (Arrays.binarySearch(this.hashes, hash) < 0) return false;
        String name = new String(bytes, start, end - start, StandardCharsets.UTF_8);
        return this.types.contains(name) || this.searchedTypes.contains(name);
    }

    private static int readUnsignedShort(@NotNull byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }

}
