package de.keksuccino.persephone.mixin.mixins.common.client;

import com.mojang.blaze3d.platform.cursor.CursorType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(CursorType.class)
public interface AccessorMixinCursorType {

    @Accessor("handle") long get_handle_Persephone();

    @Mutable @Accessor("handle") void set_handle_Persephone(long handle);

    @Invoker("<init>")
    static CursorType create_Persephone(String name, long handle) {
        throw new AssertionError();
    }

}
