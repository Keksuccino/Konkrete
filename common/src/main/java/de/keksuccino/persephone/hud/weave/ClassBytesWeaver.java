package de.keksuccino.persephone.hud.weave;

import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import java.io.IOException;
import java.io.InputStream;

/**
 * Adds the markers to classes that no mixin changes. Gets every class of every mod, so it has to be fast for the ones that draw nothing.
 */
final class ClassBytesWeaver {

    private final HudWeaver weaver;
    private final GraphicsTypes graphics;
    private final ModSources mods;

    ClassBytesWeaver(@NotNull HudWeaver weaver, @NotNull GraphicsTypes graphics, @NotNull ModSources mods) {
        this.weaver = weaver;
        this.graphics = graphics;
        this.mods = mods;
    }

    /**
     * Checks the file of a class, which is a lot faster than creating a {@link ClassNode}. A mixin can still add something that draws, but {@link WeaveExtension} takes care of classes with mixins.
     *
     * @param internalName the name with slashes
     */
    boolean canDraw(@NotNull String internalName) throws IOException {
        try (InputStream in = this.mods.openClass(internalName)) {
            return (in != null) && this.graphics.isMentionedIn(in.readAllBytes());
        }
    }

    /**
     * @return The changed class, or the same array if nothing got changed.
     */
    @NotNull
    byte[] weave(@NotNull byte[] classFile) {
        if (!this.graphics.isMentionedIn(classFile)) return classFile;
        ClassNode type = new ClassNode();
        new ClassReader(classFile).accept(type, ClassReader.EXPAND_FRAMES);
        if (!this.weave(type)) return classFile;
        // Calculating the frames again would need to load other classes, and the weaver already takes care of them
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        type.accept(writer);
        return writer.toByteArray();
    }

    boolean weave(@NotNull ClassNode type) {
        return this.weaver.weave(type, this.mods.getModOfClass(type.name), null);
    }

    /**
     * Uses everything that is needed to change a class once. On Fabric, this has to happen before the hook for classes is active. Otherwise, the first class would need the classes of this package, which need
     * the hook, which needs the classes of this package.
     */
    void warmUp() {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "de/keksuccino/persephone/hud/weave/Sample", null, "java/lang/Object", null);
        String descriptor = Type.getMethodDescriptor(Type.VOID_TYPE, Type.getObjectType(GraphicsTypes.GRAPHICS), Type.INT_TYPE);
        var method = writer.visitMethod(Opcodes.ACC_PUBLIC, "draw", descriptor, null, null);
        method.visitCode();
        method.visitVarInsn(Opcodes.ALOAD, 0);
        method.visitVarInsn(Opcodes.ALOAD, 1);
        method.visitVarInsn(Opcodes.ILOAD, 2);
        method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "de/keksuccino/persephone/hud/weave/Sample", "draw", descriptor, false);
        method.visitInsn(Opcodes.RETURN);
        method.visitMaxs(3, 3);
        method.visitEnd();
        writer.visitEnd();
        byte[] sample = writer.toByteArray();
        if (this.weave(sample) == sample) throw new IllegalStateException("[PERSEPHONE] The sample class didn't get any markers!");
    }

}
