package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compiles translated shaders with the real compiler.
 */
class GlslCompilationTest {

    private static final GlslEnvironment ENVIRONMENT = GlslEnvironment.builder("my", "MyMod").uniform("int", "myPlayerCount").build();

    private static final List<GlslTarget> TARGETS = List.of(
            new GlslTarget(false, false, false, false),
            new GlslTarget(true, false, false, false),
            new GlslTarget(false, true, true, false),
            new GlslTarget(true, true, true, false),
            new GlslTarget(true, true, false, false),
            new GlslTarget(false, true, true, true),
            new GlslTarget(true, true, true, true),
            new GlslTarget(true, true, false, true));

    private static final List<String> SHADERS = List.of(
            // Shadertoy, with a second main that must not get in the way
            """
            #define TAU 6.2831853
            vec3 palette(float t) { return 0.5 + 0.5 * cos(TAU * (vec3(1.0) * t + vec3(0.0, 0.33, 0.67))); }
            void mainImage(out vec4 fragColor, in vec2 fragCoord) {
                vec2 uv = (fragCoord * 2.0 - iResolution.xy) / iResolution.y;
                float glow = smoothstep(0.1, 0.0, abs(length(uv) - 0.5 - 0.1 * sin(iTime + iDate.w)));
                fragColor = vec4(palette(length(uv) + iGlobalTime * 0.4) * glow, glow) + texture(iChannel1, uv) * iMouse.z;
            }
            void main() { gl_FragColor = vec4(1.0); }
            """,
            // The style of old OpenGL versions
            """
            #version 120
            precision mediump float;
            uniform vec2 offset, unused[3];
            uniform mat3 rotation;
            uniform sampler2D noise;
            void main() {
                vec2 uv = myUv_MyMod + offset + (rotation * vec3(1.0)).xy;
                if (uv.x < 0.0) return;
                gl_FragColor = texture2D(noise, uv) * myOpacity + vec4(gl_FragCoord.xy / iResolution.xy, float(myPlayerCount), 0.0);
            }
            """,
            // The style of WebGL 2
            """
            #version 300 es
            precision highp float;
            out highp vec4 fragColor;
            void main() {
                fragColor = vec4(gl_FragCoord.xy / myAreaSize, 0.0, 1.0);
            }
            """,
            // Everything comes out of macros
            """
            #define ENTRY(name) void name()
            #define COUNT 2
            #define VALUE(type, name) uniform type name[COUNT]
            #ifdef VULKAN
            VALUE(float, values);
            #define COLOR(value) vec4(value)
            #else
            VALUE(vec2, values);
            #define COLOR(value) vec4(value, 0.0, 1.0)
            #endif
            ENTRY(main) { gl_FragColor = COLOR(values[1]); }
            """,
            // Copied WebGL code with a helper for cube textures that nothing calls
            """
            vec3 getReflection(samplerCube sky, vec3 direction) { return textureCube(sky, direction).rgb; }
            void main() { gl_FragColor = vec4(1.0); }
            """,
            // Cube textures don't exist, so this shader brings its own function that reads them from a normal texture
            """
            vec4 textureCube(sampler2D image, vec3 direction) { return texture2D(image, direction.xy / max(abs(direction.z), 0.001)); }
            void mainImage(out vec4 color, in vec2 position) { color = textureCube(iChannel0, vec3(position, 1.0)); }
            """);

    @Test
    void everyShaderCompilesForEveryTarget() {
        for (String shader : SHADERS) {
            for (GlslTarget target : TARGETS) {
                GlslSelection selection = GlslSelection.select(shader, GlslMode.AUTO, ENVIRONMENT, target, GlslSelection::check);
                assertEquals(List.of(), selection.problems(), () -> target + "\n" + shader);
                assertMatchesInterface(selection.variant());
            }
        }
    }

    /**
     * The renderer writes the uniforms into the memory on its own, so every position has to be exactly where the compiler expects it.
     */
    private static void assertMatchesInterface(@NotNull GlslVariant variant) {
        CompiledShader fragment = CompiledShader.ofFragment(variant);
        GlslInterface shaderInterface = variant.shaderInterface();
        assertEquals(shaderInterface.samplers(), fragment.samplers());
        assertEquals(shaderInterface.blockName(), fragment.uniformBlockName());
        assertEquals(fragment.uniformBlock(), CompiledShader.ofVertex(variant).uniformBlock());
        for (GlslBuiltIn builtIn : GlslBuiltIn.values()) {
            String name = ENVIRONMENT.getName(builtIn);
            assertEquals(fragment.uniformBlock().get(name), ENVIRONMENT.getUniform(name).getOffset(), name);
        }
        for (GlslUniform uniform : shaderInterface.uniforms()) {
            assertEquals(fragment.uniformBlock().get(uniform.getName()), uniform.getOffset(), uniform.getName());
        }
        Integer cornerRadii = fragment.uniformBlock().get(GlslInterface.getCornerRadiiName(ENVIRONMENT));
        if (cornerRadii != null) assertEquals(cornerRadii, shaderInterface.getCornerRadiiOffset());
    }

    @Test
    void uniformsOfAllTypesAreWhereTheCompilerExpectsThem() {
        StringBuilder code = new StringBuilder();
        // Every type comes after a float, so nothing is aligned by accident
        List<String> types = List.of("float", "int", "uint", "bool", "vec2", "vec3", "vec4", "ivec2", "ivec3", "uvec4", "bvec3", "mat2", "mat3", "mat4", "mat2x3", "mat4x2");
        for (String type : types) {
            code.append("uniform float before_").append(type).append(";\nuniform ").append(type).append(" single_").append(type).append(", array_").append(type).append("[3];\n");
        }
        GlslSelection selection = GlslSelection.select(code + "void main() { gl_FragColor = vec4(1.0); }", GlslMode.MAIN, ENVIRONMENT, TARGETS.getLast(), GlslSelection::check);
        assertEquals(List.of(), selection.problems());
        assertEquals((types.size() * 3) + 1, selection.variant().shaderInterface().uniforms().size());
        assertMatchesInterface(selection.variant());
    }

    @Test
    void errorsHaveTheLineOfTheOriginalCode() {
        String broken = "\n\n#version 120\nuniform float speed;\n/* two\nlines */\nvoid main() {\n    gl_FragColor = vec4(sped);\n}";
        assertError(8, "sped", broken, GlslMode.AUTO);
        // The preprocessor changes the start of the code
        assertError(9, "sped", broken.replace("uniform float speed;", "#define TYPE float\nuniform TYPE speed;"), GlslMode.AUTO);
        // The main around the mainImage comes after the code
        assertError(2, "sped", "void mainImage(out vec4 color, in vec2 position) {\n    color = vec4(sped);\n}", GlslMode.SHADERTOY);
        // The end of the code is the last line that exists
        assertError(2, "", "void main() {\n    gl_FragColor = vec4(1.0);", GlslMode.MAIN);
        // The preprocessor finds this one on its own and always reports the line after it
        assertError(4, "", "\nvoid main() {}\n#if\n#endif", GlslMode.MAIN);
    }

    private static void assertError(int line, @NotNull String messagePart, @NotNull String source, @NotNull GlslMode mode) {
        for (GlslTarget target : TARGETS) {
            List<GlslProblem> problems = GlslSelection.select(source, mode, ENVIRONMENT, target, GlslSelection::check).problems();
            assertFalse(problems.isEmpty());
            assertEquals(line, problems.getFirst().line(), problems::toString);
            assertTrue(problems.getFirst().message().contains(messagePart), problems::toString);
        }
    }

    @Test
    void longShadersWithMacrosCompile() {
        // More than the native stack of LWJGL can hold
        String source = "#define COUNT 2\nuniform float values[COUNT];\n// " + "x".repeat(100_000) + "\nvoid main() { gl_FragColor = vec4(values[1]); }";
        assertEquals(List.of(), GlslSelection.select(source, GlslMode.AUTO, ENVIRONMENT, TARGETS.getFirst(), GlslSelection::check).problems());
    }

    @Test
    void usesTheOtherFunctionIfThePreferredOneDoesNotCompile() {
        String source = "void mainImage(out vec4 color, in vec2 position) { color = vec4(1.0); }\nvoid main() { gl_FragColor = broken; }";
        GlslSelection selection = GlslSelection.select(source, GlslMode.AUTO_PREFER_MAIN, ENVIRONMENT, TARGETS.getFirst(), GlslSelection::check);
        assertEquals(GlslVariant.Kind.SHADERTOY, selection.variant().kind());
    }

    @Test
    void onlyReportsTheErrorsOfTheBestVariant() {
        // The variant for shaders with an own output would also complain about gl_FragColor
        GlslSelection selection = GlslSelection.select("void main() { gl_FragColor = vec4(broken); }", GlslMode.AUTO, ENVIRONMENT, TARGETS.getFirst(), GlslSelection::check);
        assertNull(selection.variant());
        assertEquals(1, selection.problems().size());
        assertTrue(selection.problems().getFirst().message().contains("broken"));
    }

}
