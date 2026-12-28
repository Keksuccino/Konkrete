package de.keksuccino.persephone.mixin.mixins.common.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BufferBuilder.class)
public interface AccessorMixinBufferBuilder {

    @Accessor("buffer") ByteBufferBuilder get_buffer_Persephone();

    @Accessor("format") VertexFormat get_format_Persephone();

    @Accessor("primitiveTopology") PrimitiveTopology get_primitiveTopology_Persephone();

    @Accessor("vertexSize") int get_vertexSize_Persephone();

    @Accessor("vertices") int get_vertices_Persephone();

    @Accessor("vertices") void set_vertices_Persephone(int vertices);

    @Accessor("vertexPointer") long get_vertexPointer_Persephone();

    @Accessor("vertexPointer") void set_vertexPointer_Persephone(long vertexPointer);

    @Accessor("elementsToFill") void set_elementsToFill_Persephone(int elementsToFill);

}
