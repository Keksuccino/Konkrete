package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;
import org.lwjgl.util.spvc.Spv;
import org.lwjgl.util.spvc.Spvc;
import org.lwjgl.util.spvc.SpvcReflectedResource;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * What the real compiler made out of a shader, compiled in the same way as in the game.
 *
 * @param uniformBlock The positions of all uniforms in the uniform block.
 */
record CompiledShader(@NotNull List<String> samplers, @NotNull String uniformBlockName, @NotNull Map<String, Integer> uniformBlock) {

    @NotNull
    static CompiledShader ofFragment(@NotNull GlslVariant variant) {
        return compile(variant.fragmentCode(), Shaderc.shaderc_fragment_shader);
    }

    @NotNull
    static CompiledShader ofVertex(@NotNull GlslVariant variant) {
        return compile(variant.vertexCode(), Shaderc.shaderc_vertex_shader);
    }

    @NotNull
    private static CompiledShader compile(@NotNull String code, int kind) {
        long compiler = Shaderc.shaderc_compiler_initialize();
        long options = Shaderc.shaderc_compile_options_initialize();
        Shaderc.shaderc_compile_options_set_target_env(options, Shaderc.shaderc_target_env_vulkan, Shaderc.shaderc_env_version_vulkan_1_2);
        Shaderc.shaderc_compile_options_set_auto_bind_uniforms(options, true);
        Shaderc.shaderc_compile_options_set_generate_debug_info(options);
        long result = Shaderc.shaderc_compile_into_spv(compiler, code, kind, "test", "main", options);
        try {
            assertEquals(Shaderc.shaderc_compilation_status_success, Shaderc.shaderc_result_get_compilation_status(result), () -> Shaderc.shaderc_result_get_error_message(result) + "\n" + code);
            return reflect(Shaderc.shaderc_result_get_bytes(result));
        } finally {
            Shaderc.shaderc_result_release(result);
            Shaderc.shaderc_compile_options_release(options);
            Shaderc.shaderc_compiler_release(compiler);
        }
    }

    @NotNull
    private static CompiledShader reflect(@NotNull ByteBuffer spirv) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer pointer = stack.mallocPointer(1);
            Spvc.spvc_context_create(pointer);
            long context = pointer.get(0);
            try {
                IntBuffer words = MemoryUtil.memIntBuffer(MemoryUtil.memAddress(spirv), spirv.remaining() / 4);
                assertEquals(Spvc.SPVC_SUCCESS, Spvc.spvc_context_parse_spirv(context, words, words.remaining(), pointer));
                assertEquals(Spvc.SPVC_SUCCESS, Spvc.spvc_context_create_compiler(context, Spvc.SPVC_BACKEND_NONE, pointer.get(0), Spvc.SPVC_CAPTURE_MODE_TAKE_OWNERSHIP, pointer));
                long compiler = pointer.get(0);
                Spvc.spvc_compiler_create_shader_resources(compiler, pointer);
                long resources = pointer.get(0);
                List<String> samplers = new ArrayList<>();
                for (SpvcReflectedResource sampler : getResources(resources, Spvc.SPVC_RESOURCE_TYPE_SAMPLED_IMAGE, stack)) samplers.add(sampler.nameString());
                Map<String, Integer> members = new LinkedHashMap<>();
                List<SpvcReflectedResource> blocks = getResources(resources, Spvc.SPVC_RESOURCE_TYPE_UNIFORM_BUFFER, stack);
                assertEquals(1, blocks.size());
                SpvcReflectedResource block = blocks.getFirst();
                long type = Spvc.spvc_compiler_get_type_handle(compiler, block.base_type_id());
                for (int i = 0; i < Spvc.spvc_type_get_num_member_types(type); i++) {
                    members.put(Spvc.spvc_compiler_get_member_name(compiler, block.base_type_id(), i), Spvc.spvc_compiler_get_member_decoration(compiler, block.base_type_id(), i, Spv.SpvDecorationOffset));
                }
                return new CompiledShader(samplers, block.nameString(), members);
            } finally {
                Spvc.spvc_context_destroy(context);
            }
        }
    }

    @NotNull
    private static List<SpvcReflectedResource> getResources(long resources, int type, @NotNull MemoryStack stack) {
        PointerBuffer list = stack.mallocPointer(1);
        PointerBuffer count = stack.mallocPointer(1);
        Spvc.spvc_resources_get_resource_list_for_type(resources, type, list, count);
        List<SpvcReflectedResource> result = new ArrayList<>();
        if (count.get(0) > 0L) SpvcReflectedResource.create(list.get(0), (int)count.get(0)).forEach(result::add);
        return result;
    }

}
