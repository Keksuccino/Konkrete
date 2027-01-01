package de.keksuccino.persephone.hud.check;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Changes the real HUD a little, and checks that the analyzer sees it. So these tests also fail if a new version of the game draws in a way that the analyzer doesn't understand. */
class HudAnalyzerTest {

    private static final String HUD = "net/minecraft/client/gui/Hud";
    private static final String GRAPHICS = "net/minecraft/client/gui/GuiGraphicsExtractor";
    private static final String PIPELINE = "net/minecraft/client/gui/GuiPipeline";
    private static final String IDENTIFIER = "net/minecraft/resources/Identifier";
    private static final String DRAW = "(L" + GRAPHICS + ";)V";

    @TempDir
    private Path folder;

    /** Adds code to the start of a method of the HUD. */
    private HudSnapshot analyzeWith(String method, Consumer<MethodVisitor> code) throws IOException {
        Path jar = this.folder.resolve("changed.jar");
        try (InputStream in = HudAnalyzerTest.class.getClassLoader().getResourceAsStream(HUD + ".class"); ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            assertNotNull(in);
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            new ClassReader(in.readAllBytes()).accept(new ClassVisitor(Opcodes.ASM9, writer) {

                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                    MethodVisitor visitor = super.visitMethod(access, name, descriptor, signature, exceptions);
                    if (!name.equals(method)) return visitor;
                    return new MethodVisitor(Opcodes.ASM9, visitor) {

                        @Override
                        public void visitCode() {
                            super.visitCode();
                            code.accept(this);
                        }

                    };
                }

            }, ClassReader.SKIP_FRAMES);
            zip.putNextEntry(new ZipEntry(HUD + ".class"));
            zip.write(writer.toByteArray());
        }
        return HudAnalyzer.analyze(new GameClasses(List.of(jar, GameClasses.jarOf(HUD + ".class"))));
    }

    /** graphics.blitSprite(GuiPipeline.TEXTURED, Identifier.withDefaultNamespace("hud/new"), graphics.guiWidth() / 2 - 91 - 9, 10, 9, 9) */
    private static void drawNewSprite(MethodVisitor code) {
        code.visitVarInsn(Opcodes.ALOAD, 1);
        code.visitFieldInsn(Opcodes.GETSTATIC, PIPELINE, "TEXTURED", "L" + PIPELINE + ";");
        code.visitLdcInsn("hud/new");
        code.visitMethodInsn(Opcodes.INVOKESTATIC, IDENTIFIER, "withDefaultNamespace", "(Ljava/lang/String;)L" + IDENTIFIER + ";", false);
        code.visitVarInsn(Opcodes.ALOAD, 1);
        code.visitMethodInsn(Opcodes.INVOKEVIRTUAL, GRAPHICS, "guiWidth", "()I", false);
        code.visitInsn(Opcodes.ICONST_2);
        code.visitInsn(Opcodes.IDIV);
        for (int number : new int[] {91, 9}) {
            code.visitIntInsn(Opcodes.BIPUSH, number);
            code.visitInsn(Opcodes.ISUB);
        }
        for (int number : new int[] {10, 9, 9}) code.visitIntInsn(Opcodes.BIPUSH, number);
        code.visitMethodInsn(Opcodes.INVOKEVIRTUAL, GRAPHICS, "blitSprite", "(L" + PIPELINE + ";L" + IDENTIFIER + ";IIII)V", false);
    }

    @Test
    void newDrawCallShowsUpWithSpriteAndPosition() throws IOException {
        HudSnapshot changed = this.analyzeWith("extractFood", HudAnalyzerTest::drawNewSprite);
        HudStep step = changed.methodsNamed("Hud.extractFood").getFirst().steps().getFirst();
        assertEquals("draw blitSprite GuiPipeline.TEXTURED hud/new | w/2-100, 10, 9, 9", step.toLine());
        List<SnapshotChange> changes = new HudSnapshotDiff(TestGame.MINECRAFT.current(), changed).changes();
        assertEquals(List.of(SnapshotChange.Kind.ADDED), changes.stream().map(SnapshotChange::kind).toList());
    }

    @Test
    void drawCallBetweenThePartsIsNotCovered() throws IOException {
        HudSnapshot changed = this.analyzeWith("extractRenderState", HudAnalyzerTest::drawNewSprite);
        HudCoverage coverage = new HudCoverage(changed, MappedHud.readMapping());
        assertEquals(List.of("Hud.extractRenderState"), coverage.uncovered().stream().map(HudCoverage.Uncovered::method).toList());
    }

    @Test
    void callThroughACommonInterfaceCountsAsUnclear() throws IOException {
        HudSnapshot changed = this.analyzeWith("extractRenderState", code -> {
            code.visitInsn(Opcodes.ACONST_NULL);
            code.visitVarInsn(Opcodes.ALOAD, 1);
            code.visitMethodInsn(Opcodes.INVOKEINTERFACE, "net/minecraft/client/gui/components/Renderable", "extractRenderState", DRAW, true);
        });
        assertTrue(changed.methodsNamed("Hud.extractRenderState").getFirst().steps().getFirst().isUnclear());
    }

    @Test
    void valuesOfConstantsAndEnumsAreKnown() {
        HudSnapshot hud = TestGame.MINECRAFT.current();
        HudStep heart = hud.methodsNamed("Hud.extractHeart").getFirst().steps().getFirst();
        Set<String> sprites = hud.texturesOf(heart);
        assertTrue(sprites.contains("hud/heart/full"));
        assertTrue(sprites.contains("hud/heart/withered_hardcore_half_blinking"));
    }

}
