package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The same compiler that Minecraft uses, but it returns its errors instead of only logging them. It needs no GPU and works in every thread.
 */
final class GlslCompiler {

    static final String HEADER = "#version 330\n#extension GL_ARB_separate_shader_objects : require\n";
    static final int HEADER_LINES = 2;

    private static final String FILE_NAME = "shader";
    private static final Pattern ERROR_PATTERN = Pattern.compile("^" + FILE_NAME + ":(\\d+): error: (.*)$");
    /** Messages about nothing specific start with an empty name: {@code '' : syntax error}. */
    private static final Pattern EMPTY_NAME_PATTERN = Pattern.compile("^'' :\\s*");

    private GlslCompiler() {
    }

    /**
     * @return The errors in the fragment shader, with the lines they have in this code. Empty if it's fine.
     */
    @NotNull
    static List<GlslProblem> check(@NotNull String code) {
        long options = createOptions(true);
        try {
            // These have to be the same options that Minecraft's compiler of the same name uses, otherwise the results of both can differ
            Shaderc.shaderc_compile_options_set_auto_bind_uniforms(options, true);
            Shaderc.shaderc_compile_options_set_preserve_bindings(options, false);
            return parseErrors(compile(code, (compiler, text, name, main) -> Shaderc.shaderc_compile_into_spv(compiler, text, Shaderc.shaderc_fragment_shader, name, main, options), null));
        } finally {
            Shaderc.shaderc_compile_options_release(options);
        }
    }

    /**
     * Resolves all macros and conditions. Every line keeps its number, plus the lines of {@link #HEADER}, which is part of the result.
     *
     * @param vulkan What the macros and conditions of the shader see. It's only about them, Minecraft compiles shaders for OpenGL and Vulkan the same way.
     * @throws GlslSyntaxException With the lines of the given code.
     */
    @NotNull
    static String preprocess(@NotNull String code, boolean vulkan) throws GlslSyntaxException {
        long options = createOptions(vulkan);
        try {
            if (vulkan) {
                // Shaders use them to find out if they run on Vulkan
                Shaderc.shaderc_compile_options_add_macro_definition(options, "gl_VertexID", "gl_VertexIndex");
                Shaderc.shaderc_compile_options_add_macro_definition(options, "gl_InstanceID", "gl_InstanceIndex");
            }
            String[] output = new String[1];
            String errors = compile(HEADER + code, (compiler, text, name, main) -> Shaderc.shaderc_compile_into_preprocessed_text(compiler, text, Shaderc.shaderc_fragment_shader, name, main, options), output);
            if (errors != null) {
                throw new GlslSyntaxException(parseErrors(errors).stream().map(error -> new GlslProblem(Math.max(0, error.line() - HEADER_LINES), error.message())).toList());
            }
            return output[0];
        } finally {
            Shaderc.shaderc_compile_options_release(options);
        }
    }

    private static long createOptions(boolean vulkan) {
        long options = Shaderc.shaderc_compile_options_initialize();
        if (options == 0L) throw new IllegalStateException("Failed to create the options of the shader compiler");
        if (vulkan) {
            Shaderc.shaderc_compile_options_set_target_env(options, Shaderc.shaderc_target_env_vulkan, Shaderc.shaderc_env_version_vulkan_1_2);
        } else {
            Shaderc.shaderc_compile_options_set_target_env(options, Shaderc.shaderc_target_env_opengl, Shaderc.shaderc_env_version_opengl_4_5);
        }
        Shaderc.shaderc_compile_options_set_generate_debug_info(options);
        Shaderc.shaderc_compile_options_set_optimization_level(options, Shaderc.shaderc_optimization_level_zero);
        return options;
    }

    /**
     * @param output Receives the result as text, if it's not NULL.
     * @return The messages of the compiler, or NULL if it worked.
     */
    @Nullable
    private static String compile(@NotNull String code, @NotNull CompileCall call, String @Nullable [] output) {
        // The versions of the compile methods that take a String put it on the small stack of LWJGL, which overflows with long shaders
        ByteBuffer text = MemoryUtil.memUTF8(code, false);
        ByteBuffer name = MemoryUtil.memUTF8(FILE_NAME);
        ByteBuffer main = MemoryUtil.memUTF8("main");
        long result = 0L;
        try {
            result = call.run(Handle.COMPILER, text, name, main);
            if (result == 0L) return "The compiler returned no result.";
            if (Shaderc.shaderc_result_get_compilation_status(result) != Shaderc.shaderc_compilation_status_success) {
                String message = Shaderc.shaderc_result_get_error_message(result);
                return ((message == null) || message.isBlank()) ? "The compiler failed without a message." : message.strip();
            }
            if (output != null) {
                ByteBuffer bytes = Shaderc.shaderc_result_get_bytes(result);
                if (bytes == null) return "The compiler returned an empty result.";
                output[0] = MemoryUtil.memUTF8(bytes);
            }
            return null;
        } finally {
            if (result != 0L) Shaderc.shaderc_result_release(result);
            MemoryUtil.memFree(main);
            MemoryUtil.memFree(name);
            MemoryUtil.memFree(text);
        }
    }

    @NotNull
    private static List<GlslProblem> parseErrors(@Nullable String messages) {
        if (messages == null) return List.of();
        List<GlslProblem> problems = new ArrayList<>();
        for (String line : messages.split("\n")) {
            Matcher matcher = ERROR_PATTERN.matcher(line);
            if (matcher.matches()) problems.add(new GlslProblem(Integer.parseInt(matcher.group(1)), EMPTY_NAME_PATTERN.matcher(matcher.group(2)).replaceFirst("").strip()));
        }
        // A message without a line, for example that the whole shader is too complex
        if (problems.isEmpty()) problems.add(new GlslProblem(0, messages));
        return problems;
    }

    @FunctionalInterface
    private interface CompileCall {

        long run(long compiler, @NotNull ByteBuffer text, @NotNull ByteBuffer name, @NotNull ByteBuffer main);

    }

    /**
     * Creating a compiler takes much longer than using it, so there is only one for the whole game. It can get used by multiple threads at the same time.
     */
    private static final class Handle {

        private static final long COMPILER = create();

        private static long create() {
            long compiler = Shaderc.shaderc_compiler_initialize();
            if (compiler == 0L) throw new IllegalStateException("Failed to create the shader compiler");
            return compiler;
        }

    }

}
