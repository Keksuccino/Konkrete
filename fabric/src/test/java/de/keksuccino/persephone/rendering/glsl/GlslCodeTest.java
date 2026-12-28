package de.keksuccino.persephone.rendering.glsl;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlslCodeTest {

    private static final String SOURCE = "void main() { gl_FragColor = texture(noise, vec2(0.0)) + texture(iChannel1, vec2(0.0)); }\nuniform sampler2D noise;";

    @Test
    void channelsWithoutInputsShowTheTextures() {
        GlslCode code = GlslCode.builder().pass(GlslPass.IMAGE, SOURCE).pass(GlslPass.BUFFER_A, SOURCE, GlslInput.BUFFER_A).build();
        assertEquals(List.of(GlslInput.TEXTURE_0, GlslInput.TEXTURE_1, GlslInput.TEXTURE_2, GlslInput.TEXTURE_3), getInputs(code, GlslPass.IMAGE));
        assertEquals(List.of(GlslInput.BUFFER_A, GlslInput.NONE, GlslInput.NONE, GlslInput.NONE), getInputs(code, GlslPass.BUFFER_A));
        assertThrows(IllegalArgumentException.class, () -> GlslCode.builder().pass(GlslPass.IMAGE, SOURCE, new GlslInput[5]));
    }

    @NotNull
    private static List<GlslInput> getInputs(@NotNull GlslCode code, @NotNull GlslPass pass) {
        return List.of(code.getInput(pass, 0), code.getInput(pass, 1), code.getInput(pass, 2), code.getInput(pass, 3));
    }

    @Test
    void blankCodeIsNoCode() {
        GlslCode code = GlslCode.builder().pass(GlslPass.IMAGE, " \n").pass(GlslPass.BUFFER_C, null).build();
        assertTrue(code.isEmpty());
        assertFalse(code.hasPass(GlslPass.BUFFER_C));
        assertEquals(List.of(), code.check());
    }

    @Test
    void equalCodeIsEqual() {
        GlslCode code = GlslCode.of(SOURCE);
        GlslCode same = GlslCode.builder().pass(GlslPass.IMAGE, new StringBuilder(SOURCE).toString()).environment(GlslEnvironment.builder("mc", "Persephone").build()).build();
        assertEquals(code, same);
        assertEquals(code.hashCode(), same.hashCode());
        assertNotEquals(code, GlslCode.builder().pass(GlslPass.IMAGE, SOURCE).blending(false).build());
        assertNotEquals(code, GlslCode.builder().pass(GlslPass.IMAGE, SOURCE, GlslInput.NONE).build());
    }

    @Test
    void passesOnlyRestartIfSomethingOfThemChanged() {
        GlslCode code = GlslCode.builder().pass(GlslPass.BUFFER_A, SOURCE).pass(GlslPass.IMAGE, SOURCE).build();
        GlslCode otherImage = GlslCode.builder().pass(GlslPass.BUFFER_A, SOURCE).pass(GlslPass.IMAGE, SOURCE + " ").blending(false).build();
        assertTrue(otherImage.hasSamePass(code, GlslPass.BUFFER_A));
        assertFalse(otherImage.hasSamePass(code, GlslPass.IMAGE));
        assertFalse(GlslCode.builder().pass(GlslPass.BUFFER_A, SOURCE, GlslInput.BUFFER_A).build().hasSamePass(code, GlslPass.BUFFER_A));
        assertFalse(GlslCode.builder().pass(GlslPass.BUFFER_A, SOURCE).mode(GlslMode.MAIN).build().hasSamePass(code, GlslPass.BUFFER_A));
        assertFalse(code.hasSamePass(null, GlslPass.BUFFER_A));
    }

    @Test
    void checkReportsTheErrorsOfAllPasses() {
        GlslCode code = GlslCode.builder().pass(GlslPass.BUFFER_B, "\nvoid main() { broken(); }").pass(GlslPass.IMAGE, "float one = 1.0;").pass(GlslPass.BUFFER_A, SOURCE).build();
        List<GlslError> errors = code.check();
        assertEquals(List.of(GlslPass.BUFFER_B, GlslPass.IMAGE), errors.stream().map(GlslError::pass).toList());
        assertEquals(List.of(2, 0), errors.stream().map(GlslError::line).toList());
    }

    @Test
    void buffersSeeTheNewImagesOfTheBuffersBeforeThem() {
        assertTrue(GlslPass.BUFFER_A.rendersBefore(GlslPass.BUFFER_B));
        assertFalse(GlslPass.BUFFER_B.rendersBefore(GlslPass.BUFFER_B));
        assertFalse(GlslPass.BUFFER_C.rendersBefore(GlslPass.BUFFER_B));
        assertTrue(GlslPass.BUFFER_D.rendersBefore(GlslPass.IMAGE));
    }

    @Test
    void pipelinesReplaceTheAlphaOfTheScreen() throws GlslSyntaxException {
        BlendFunction blending = createPipeline(new GlslTarget(true, true, true, false)).getColorTargetStates().getFirst().blendFunction().orElseThrow();
        assertEquals(BlendFactor.SRC_ALPHA, blending.color().sourceFactor());
        assertEquals(BlendFactor.ONE_MINUS_SRC_ALPHA, blending.color().destFactor());
        assertEquals(BlendFactor.ONE, blending.alpha().sourceFactor());
        assertEquals(BlendFactor.ZERO, blending.alpha().destFactor());
        assertTrue(createPipeline(new GlslTarget(true, true, false, false)).getColorTargetStates().getFirst().blendFunction().isEmpty());
        assertTrue(createPipeline(new GlslTarget(true, true, false, true)).getColorTargetStates().getFirst().blendFunction().isPresent());
    }

    @Test
    void pipelinesKnowTheUniformBlockAndAllUsedSamplers() throws GlslSyntaxException {
        List<BindGroupLayout.UniformDescription> uniforms = createPipeline(new GlslTarget(false, false, false, false)).getBindGroupLayouts().getFirst().uniforms();
        assertEquals(List.of("PersephoneUniforms", "iChannel1", "noise"), uniforms.stream().map(BindGroupLayout.UniformDescription::name).toList());
    }

    @NotNull
    private static RenderPipeline createPipeline(@NotNull GlslTarget target) throws GlslSyntaxException {
        GlslInterface shaderInterface = GlslTranslator.translate(SOURCE, GlslMode.AUTO, GlslEnvironment.DEFAULT, target).getFirst().shaderInterface();
        return GlslProgram.createPipeline(Identifier.withDefaultNamespace("test"), shaderInterface, target);
    }

}
