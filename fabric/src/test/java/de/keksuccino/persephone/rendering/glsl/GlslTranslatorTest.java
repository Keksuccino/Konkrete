package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.rendering.glsl.GlslVariant.Kind;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlslTranslatorTest {

    private static final GlslEnvironment ENVIRONMENT = GlslEnvironment.builder("my", "MyMod").uniform("int", "myVariableCount").build();
    private static final GlslTarget OPENGL_BUFFER = new GlslTarget(false, false, false, false);
    private static final GlslTarget OPENGL_IMAGE = new GlslTarget(false, true, true, false);
    private static final GlslTarget VULKAN_IMAGE = new GlslTarget(true, true, true, false);

    private static final String MAIN = "void main() { gl_FragColor = vec4(1.0); }";
    private static final String MAIN_IMAGE = "void mainImage(out vec4 color, in vec2 position) { color = vec4(1.0); }";

    /** All built-in uniforms and {@code myVariableCount}, in exactly this order. */
    private static final String BUILT_IN_UNIFORMS = """
                vec4 myRenderArea_MyMod;
                vec2 myRenderTargetSize_MyMod;
                vec3 iResolution;
                float iTime;
                float iTimeDelta;
                float iFrameRate;
                int iFrame;
                vec4 iMouse;
                vec4 iDate;
                float iSampleRate;
                float iChannelTime[4];
                vec3 iChannelResolution[4];
                vec2 myAreaOffset;
                vec2 myAreaSize;
                vec2 myAreaPosition;
                vec2 myAreaTopLeft;
                vec2 myScreenSize;
                float myGuiScale;
                vec4 myMouse;
                vec2 myMouseDelta;
                ivec4 myMouseButtons;
                ivec4 myMouseClickCount;
                ivec4 myMouseReleaseCount;
                vec2 myMouseScroll;
                vec2 myMouseScrollTotal;
                ivec4 myKeyEvent;
                int myKeyEventCount;
                ivec4 myCharEvent;
                int myCharEventCount;
                ivec4 myDateParts;
                ivec4 myTimeParts;
                int myDayOfYear;
                int myWeekOfYear;
                int myUnixTimeSeconds;
                int myUnixTimeMilliseconds;
                float myPartialTick;
                float myGameDeltaTicks;
                float myRealtimeDeltaTicks;
                int myInWorld;
                int myIsPaused;
                float myOpacity;
                int myVariableCount;
            """;

    /**
     * Users have shaders that were made for exactly this output. If this test fails, don't just change the expected code, but make sure that all of them still render the same picture.
     */
    @Test
    void theGeneratedCodeNeverChanges() throws GlslSyntaxException {
        String shadertoy = """
                uniform float speed; // Comment
                void mainImage(out vec4 color, in vec2 position) {
                    color = texture2D(iChannel2, position / iResolution.xy) * speed;
                }""";
        GlslVariant image = GlslTranslator.translate(shadertoy, GlslMode.SHADERTOY, ENVIRONMENT, VULKAN_IMAGE).getFirst();
        assertEquals("""
                #version 330
                #extension GL_ARB_separate_shader_objects : require
                layout(location = 0) in vec2 myUv_MyMod;
                layout(location = 0) out vec4 myOutputColor_MyMod;
                #define iGlobalTime iTime
                #define texture2D texture
                #define textureCube texture
                uniform sampler2D iChannel2;
                layout(std140) uniform MyModUniforms {
                """ + BUILT_IN_UNIFORMS + """
                    float speed;
                };
                """ + " ".repeat("uniform float speed;".length()) + """
                 // Comment
                void mainImage(out vec4 color, in vec2 position) {
                    color = texture2D(iChannel2, position / iResolution.xy) * speed;
                }

                void main() {
                    vec4 myColor_MyMod = vec4(0.0);
                    mainImage(myColor_MyMod, gl_FragCoord.xy - myAreaOffset);
                    myOutputColor_MyMod = vec4(myColor_MyMod.rgb, myColor_MyMod.a * myOpacity);
                }
                """, image.fragmentCode());
        assertEquals("""
                #version 330
                #extension GL_ARB_separate_shader_objects : require
                layout(std140) uniform MyModUniforms {
                """ + BUILT_IN_UNIFORMS + """
                    float speed;
                };
                layout(location = 0) out vec2 myUv_MyMod;
                void main() {
                    const vec2 myVertices[6] = vec2[6](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 1.0));
                    vec2 myUv = myVertices[gl_VertexIndex];
                    vec2 myPixel = myRenderArea_MyMod.xy + myUv * myRenderArea_MyMod.zw;
                    gl_Position = vec4(myPixel / myRenderTargetSize_MyMod * 2.0 - 1.0, 0.0, 1.0);
                    myUv_MyMod = (myPixel - myAreaOffset) / myAreaSize;
                }
                """, image.vertexCode());

        GlslVariant buffer = GlslTranslator.translate(MAIN, GlslMode.MAIN, ENVIRONMENT, OPENGL_BUFFER).getFirst();
        assertEquals("""
                #version 330
                #extension GL_ARB_separate_shader_objects : require
                layout(location = 0) in vec2 myUv_MyMod;
                layout(location = 0) out vec4 myOutputColor_MyMod;
                #define iGlobalTime iTime
                #define texture2D texture
                #define textureCube texture
                layout(std140) uniform MyModUniforms {
                """ + BUILT_IN_UNIFORMS + """
                };
                #define gl_FragColor myOutputColor_MyMod
                """ + MAIN + "\n", buffer.fragmentCode());
        // Minecraft's render targets start at the bottom on both backends, so an image that gets flipped on one of them would be upside down there
        assertEquals(image.vertexCode(), GlslTranslator.translate(shadertoy, GlslMode.SHADERTOY, ENVIRONMENT, OPENGL_IMAGE).getFirst().vertexCode());
    }

    @Test
    void opacityOnlyChangesTheImage() throws GlslSyntaxException {
        assertTrue(translateFirst(MAIN_IMAGE, GlslMode.AUTO, OPENGL_IMAGE).fragmentCode().contains("myColor_MyMod.a * myOpacity"));
        assertFalse(translateFirst(MAIN_IMAGE, GlslMode.AUTO, OPENGL_BUFFER).fragmentCode().contains("* myOpacity"));
    }

    @Test
    void theModeDecidesWhichFunctionComesFirst() throws GlslSyntaxException {
        String both = MAIN_IMAGE + "\n" + MAIN;
        assertEquals(List.of(Kind.SHADERTOY, Kind.FRAG_COLOR, Kind.OWN_OUTPUT), getKinds(both, GlslMode.AUTO));
        assertEquals(List.of(Kind.FRAG_COLOR, Kind.OWN_OUTPUT, Kind.SHADERTOY), getKinds(both, GlslMode.AUTO_PREFER_MAIN));
        assertEquals(List.of(Kind.SHADERTOY), getKinds(both, GlslMode.SHADERTOY));
        assertEquals(List.of(Kind.FRAG_COLOR, Kind.OWN_OUTPUT), getKinds(both, GlslMode.MAIN));
        assertEquals(List.of(Kind.FRAG_COLOR, Kind.OWN_OUTPUT), getKinds(MAIN, GlslMode.AUTO));
        assertEquals(List.of(), getKinds(MAIN, GlslMode.SHADERTOY));
        assertEquals(List.of(), getKinds(MAIN_IMAGE, GlslMode.MAIN));
        assertEquals(List.of(), getKinds("// " + MAIN + "\n/* " + MAIN_IMAGE + " */", GlslMode.AUTO));
    }

    @Test
    void anOwnOutputComesBeforeGlFragColor() throws GlslSyntaxException {
        assertEquals(Kind.OWN_OUTPUT, getKinds("out vec4 color;\nvoid main() { color = vec4(1.0); }", GlslMode.AUTO).getFirst());
        assertEquals(Kind.OWN_OUTPUT, getKinds("out lowp vec4 color;\nvoid main() { color = vec4(1.0); }", GlslMode.AUTO).getFirst());
        assertEquals(Kind.FRAG_COLOR, getKinds("out vec4 color;\n" + MAIN, GlslMode.AUTO).getFirst());
        // The parameter of a function is no output of the shader
        assertEquals(Kind.FRAG_COLOR, getKinds("void set(\nout vec4 color) { color = vec4(1.0); }\nvoid main() {}", GlslMode.AUTO).getFirst());
    }

    @Test
    void functionsDoNotNeedTheirOwnLine() throws GlslSyntaxException {
        assertEquals(Kind.FRAG_COLOR, getKinds("float one() { return 1.0; } void main() { gl_FragColor = vec4(one()); }", GlslMode.MAIN).getFirst());
    }

    @Test
    void outputsOnlyGetALocationIfTheyHaveNone() throws GlslSyntaxException {
        assertTrue(translateFirst("out vec4 color;\nvoid main() {}", GlslMode.MAIN, OPENGL_IMAGE).fragmentCode().contains("\nlayout(location = 0) out vec4 color;"));
        assertTrue(translateFirst("layout(location=0) out vec4 color;\nvoid main() {}", GlslMode.MAIN, OPENGL_IMAGE).fragmentCode().contains("\nlayout(location=0) out vec4 color;"));
    }

    @Test
    void theUnusedMainDisappears() throws GlslSyntaxException {
        String source = """
                void main();
                float helper() { return 1.0; }
                void main() {
                    if (true) { /* } { */ gl_FragColor = vec4(1.0); }
                    // }
                }
                """ + MAIN_IMAGE;
        String code = translateFirst(source, GlslMode.SHADERTOY, OPENGL_IMAGE).fragmentCode();
        assertFalse(code.contains("gl_FragColor"));
        assertTrue(code.contains("void main();"));
        assertTrue(code.contains("float helper() { return 1.0; }"));
        assertTrue(code.contains(MAIN_IMAGE));
    }

    @Test
    void versionAndPrecisionDisappearButNoLineDoes() throws GlslSyntaxException {
        GlslVariant variant = translateFirst("\uFEFF#version 300 es\r\n// precision highp int;\rfloat one = 1.0;\nprecision mediump float;\r\n" + MAIN, GlslMode.AUTO, OPENGL_IMAGE);
        assertTrue(variant.fragmentCode().endsWith("\n// precision highp int;\nfloat one = 1.0;\n" + " ".repeat("precision mediump float;".length()) + "\n" + MAIN + "\n"));
        assertEquals(new GlslProblem(5, "x"), variant.toOriginalLine(new GlslProblem(variant.firstLine() + 3, "x")));
        // Errors in the generated code in front of it have no line that the author could see
        assertEquals(new GlslProblem(0, "x"), variant.toOriginalLine(new GlslProblem(variant.firstLine() - 1, "x")));
    }

    @Test
    void onlyUsedSamplersStay() throws GlslSyntaxException {
        String source = """
                uniform sampler2D iChannel0;
                uniform highp sampler2D noise, unused;
                // iChannel1 and iChannel2
                void main() { gl_FragColor = texture(noise, vec2(0.0)) + texture(iChannel3, vec2(0.0)); }
                """;
        GlslVariant variant = translateFirst(source, GlslMode.AUTO, OPENGL_IMAGE);
        assertEquals(List.of("iChannel3", "noise"), variant.shaderInterface().samplers());
        assertTrue(variant.fragmentCode().contains("\nuniform sampler2D iChannel3;\nuniform sampler2D noise;\nlayout(std140)"));
    }

    @Test
    void uniformsOfTheEnvironmentCanGetDeclaredAgain() throws GlslSyntaxException {
        GlslVariant variant = translateFirst("uniform float iTime, iChannelTime[4];\nuniform int myVariableCount;\n" + MAIN, GlslMode.AUTO, OPENGL_IMAGE);
        assertEquals(List.of("myVariableCount"), variant.shaderInterface().uniforms().stream().map(GlslUniform::getName).toList());
        assertProblem(1, "uniform int iTime;");
        assertProblem(1, "uniform float iChannelTime[3];");
        assertProblem(1, "uniform vec4 myRenderArea_MyMod;");
        assertProblem(1, "uniform float iChannel0;");
    }

    @Test
    void rejectsUniformsThatMinecraftDoesNotSupport() {
        assertProblem(2, "\nuniform samplerCube sky;");
        assertProblem(2, "\nuniform sampler2D images[2];");
        assertProblem(2, "\nuniform image2D pixels;");
        assertProblem(2, "\nuniform Block { float value; };");
        assertProblem(2, "\nuniform Struct value;");
        assertProblem(2, "\nuniform float value = 1.0;");
        assertProblem(2, "\nuniform float values[0];");
        assertProblem(3, "\nuniform float first;\nuniform vec2 first;");
        // 16 KB are 1024 vectors, and the built-in uniforms need some of them
        assertProblem(3, "\nuniform vec4 some[500];\nuniform vec4 many[500];");
        assertProblem(2, "\nuniform vec4 tooMany[2000000000];");
    }

    @Test
    void reportsAllBrokenUniformsAtOnce() {
        GlslSyntaxException exception = assertThrows(GlslSyntaxException.class, () -> translateFirst("uniform sampler3D a;\n\nuniform int iTime;\n" + MAIN, GlslMode.AUTO, OPENGL_IMAGE));
        assertEquals(List.of(1, 3), exception.getProblems().stream().map(GlslProblem::line).toList());
    }

    @Test
    void onlyResolvesMacrosThatChangeUniformsOrFunctions() throws GlslSyntaxException {
        // The preprocessor doesn't know what the GPU supports, so these conditions have to stay for the real compiler
        String untouched = "#define VALUE 1.0\n#ifdef GL_ARB_gpu_shader_int64\n#error can't work\n#endif\n#define UNUSED(name) uniform float name\nvoid main() { gl_FragColor = vec4(VALUE); }";
        assertTrue(translateFirst(untouched, GlslMode.AUTO, OPENGL_IMAGE).fragmentCode().contains(untouched));

        GlslVariant array = translateFirst("#define COUNT 3\nuniform float values[COUNT];\n" + MAIN, GlslMode.AUTO, OPENGL_IMAGE);
        assertEquals(3, getUniform(array, "values").getArrayLength());
        GlslVariant generated = translateFirst("#define ADD(type, name) uniform type name\nADD(vec2, offset);\n" + MAIN, GlslMode.AUTO, OPENGL_IMAGE);
        assertEquals("vec2", getUniform(generated, "offset").getType());
        assertFalse(translateFirst("#define ENTRY main\nvoid ENTRY() {}", GlslMode.AUTO, OPENGL_IMAGE).fragmentCode().contains("ENTRY"));
        assertFalse(translateFirst("#define NOTHING void\nNOTHING main() {}", GlslMode.AUTO, OPENGL_IMAGE).fragmentCode().contains("NOTHING"));
    }

    @Test
    void conditionsCanDependOnVulkan() throws GlslSyntaxException {
        String source = "#if defined(VULKAN) && defined(gl_VertexID)\nuniform float value;\n#else\nuniform vec2 value;\n#endif\n" + MAIN;
        assertEquals("vec2", getUniform(translateFirst(source, GlslMode.AUTO, OPENGL_IMAGE), "value").getType());
        assertEquals("float", getUniform(translateFirst(source, GlslMode.AUTO, VULKAN_IMAGE), "value").getType());
    }

    @Test
    void anApostropheInAMessageHidesNothing() throws GlslSyntaxException {
        String source = "#ifdef A\n#error can't do a\n#else\nuniform float value;\n#endif\n#ifdef B\n#error can't do b\n#endif\n" + MAIN;
        assertEquals("float", getUniform(translateFirst(source, GlslMode.AUTO, OPENGL_IMAGE), "value").getType());
    }

    @Test
    void roundCornersWorkForAllKindsOfShaders() throws GlslSyntaxException {
        GlslTarget round = new GlslTarget(false, true, true, true);
        assertTrue(translateFirst(MAIN_IMAGE, GlslMode.AUTO, round).fragmentCode().contains("    myOutputColor_MyMod.a *= myCornerAlpha_MyMod();\n}\n"));
        assertTrue(translateFirst(MAIN, GlslMode.AUTO, round).fragmentCode().endsWith(MAIN + "\n\n#undef main\nvoid main() {\n    myMain_MyMod();\n    myOutputColor_MyMod.a *= myCornerAlpha_MyMod();\n}\n"));
        assertTrue(translateFirst("out mediump vec4 color;\nvoid main() { color = vec4(1.0); }", GlslMode.AUTO, round).fragmentCode().contains("    color.a *= myCornerAlpha_MyMod();\n"));
        // Without blending, the alpha of the shader has no meaning, but the corners still have to show what is behind them
        GlslTarget opaque = new GlslTarget(false, true, false, true);
        assertTrue(opaque.usesBlending());
        assertTrue(translateFirst(MAIN, GlslMode.AUTO, opaque).fragmentCode().contains("    myOutputColor_MyMod.a = 1.0;\n    myOutputColor_MyMod.a *= "));
    }

    @NotNull
    private static GlslVariant translateFirst(@NotNull String source, @NotNull GlslMode mode, @NotNull GlslTarget target) throws GlslSyntaxException {
        return GlslTranslator.translate(source, mode, ENVIRONMENT, target).getFirst();
    }

    @NotNull
    private static List<Kind> getKinds(@NotNull String source, @NotNull GlslMode mode) throws GlslSyntaxException {
        return GlslTranslator.translate(source, mode, ENVIRONMENT, OPENGL_IMAGE).stream().map(GlslVariant::kind).toList();
    }

    @NotNull
    private static GlslUniform getUniform(@NotNull GlslVariant variant, @NotNull String name) {
        return variant.shaderInterface().uniforms().stream().filter(uniform -> uniform.getName().equals(name)).findFirst().orElseThrow();
    }

    private static void assertProblem(int line, @NotNull String uniforms) {
        GlslSyntaxException exception = assertThrows(GlslSyntaxException.class, () -> translateFirst(uniforms + "\n" + MAIN, GlslMode.AUTO, OPENGL_IMAGE));
        assertEquals(List.of(line), exception.getProblems().stream().map(GlslProblem::line).toList());
    }

}
