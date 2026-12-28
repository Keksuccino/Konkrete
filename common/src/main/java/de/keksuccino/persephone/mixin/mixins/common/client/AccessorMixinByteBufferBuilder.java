package de.keksuccino.persephone.mixin.mixins.common.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ByteBufferBuilder.class)
public interface AccessorMixinByteBufferBuilder {

    @Accessor("pointer") long get_pointer_Persephone();

    @Accessor("writeOffset") long get_writeOffset_Persephone();

    @Accessor("writeOffset") void set_writeOffset_Persephone(long writeOffset);

}
