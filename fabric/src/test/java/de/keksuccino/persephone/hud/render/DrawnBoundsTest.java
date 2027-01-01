package de.keksuccino.persephone.hud.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class DrawnBoundsTest {

    private static final ScreenRectangle CROSSHAIR = new ScreenRectangle(312, 172, 16, 16);
    private static final ScreenRectangle SCREEN = new ScreenRectangle(0, 0, 640, 360);

    @Nullable
    private static ScreenRectangle measure(@NotNull GuiElementRenderState element, boolean alwaysVisible) {
        return DrawnBounds.of(element, alwaysVisible, SCREEN.width(), SCREEN.height());
    }

    @Test
    void trustsNormalBounds() {
        ScreenRectangle bounds = new ScreenRectangle(300, 170, 40, 40);
        assertSame(bounds, measure(new Quad(CROSSHAIR, null, bounds), false));
    }

    @Test
    void measuresThingsThatClaimToBeTooBig() {
        assertEquals(CROSSHAIR, measure(new Quad(CROSSHAIR, null, new ScreenRectangle(320, 180, 1280, 720)), false));
        assertEquals(CROSSHAIR, measure(new Quad(CROSSHAIR, null, new ScreenRectangle(320, 180, 320, 180)), false));
        assertEquals(CROSSHAIR, measure(new Quad(CROSSHAIR, null, SCREEN), false));
        assertEquals(new ScreenRectangle(312, 172, 8, 16), measure(new Quad(CROSSHAIR, new ScreenRectangle(300, 100, 20, 200), SCREEN), false));
    }

    @Test
    void keepsTheBoundsIfTheShaderMovesTheVertices() {
        ScreenRectangle bounds = new ScreenRectangle(600, 300, 100, 100);
        assertSame(bounds, measure(new Quad(new ScreenRectangle(0, 0, 1, 1), null, bounds), false));
    }

    @Test
    void missingBoundsOnlyMatterIfVanillaLooksAtThem() {
        assertNull(measure(new Quad(CROSSHAIR, null, null), false));
        assertEquals(CROSSHAIR, measure(new Quad(CROSSHAIR, null, null), true));
    }

    @Test
    void survivesElementsThatNeedRealBuffer() {
        GuiElementRenderState picky = new Quad(CROSSHAIR, null, SCREEN) {

            @Override
            public void buildVertices(VertexConsumer vertexConsumer) {
                throw new ClassCastException();
            }

        };
        for (int i = 0; i < 2; i++) assertSame(SCREEN, measure(picky, false));
    }

    private static class Quad implements GuiElementRenderState {

        private final ScreenRectangle area;
        private final ScreenRectangle scissor;
        private final ScreenRectangle bounds;

        private Quad(@NotNull ScreenRectangle area, @Nullable ScreenRectangle scissor, @Nullable ScreenRectangle bounds) {
            this.area = area;
            this.scissor = scissor;
            this.bounds = bounds;
        }

        @Override
        public void buildVertices(VertexConsumer vertexConsumer) {
            vertexConsumer.addVertex(this.area.left(), this.area.top(), 0.0F).setColor(-1);
            vertexConsumer.addVertex(this.area.left(), this.area.bottom(), 0.0F).setColor(-1);
            vertexConsumer.addVertex(this.area.right(), this.area.bottom(), 0.0F).setColor(-1);
            vertexConsumer.addVertex(this.area.right(), this.area.top(), 0.0F).setColor(-1);
        }

        @Override
        public GuiPipeline pipeline() {
            return null;
        }

        @Override
        public TextureSetup textureSetup() {
            return null;
        }

        @Override
        public ScreenRectangle scissorArea() {
            return this.scissor;
        }

        @Override
        public ScreenRectangle bounds() {
            return this.bounds;
        }

    }

}
