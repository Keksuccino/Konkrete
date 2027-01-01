package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;

/**
 * A lambda or method reference, at the place where the code creates it.
 *
 * @param body The method with the code of the lambda, or the referenced method.
 * @param virtual If the referenced method can be overridden.
 * @param type The functional interface it implements.
 * @param interfaceMethod The name of the interface method.
 * @param interfaceDescriptor The descriptor of the interface method.
 */
record Lambda(@NotNull MethodId body, boolean virtual, @NotNull String type, @NotNull String interfaceMethod, @NotNull String interfaceDescriptor) {

    /** Reads the lambda that an instruction creates. Returns {@code null} if it does something else, like joining strings. */
    @Nullable
    static Lambda of(@NotNull InvokeDynamicInsnNode insn) {
        if (!insn.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")) return null;
        Handle handle = (Handle) insn.bsmArgs[1];
        boolean virtual = handle.getTag() == Opcodes.H_INVOKEVIRTUAL || handle.getTag() == Opcodes.H_INVOKEINTERFACE;
        MethodId body = new MethodId(handle.getOwner(), handle.getName(), handle.getDesc());
        return new Lambda(body, virtual, Type.getReturnType(insn.desc).getInternalName(), insn.name, ((Type) insn.bsmArgs[0]).getDescriptor());
    }

}
