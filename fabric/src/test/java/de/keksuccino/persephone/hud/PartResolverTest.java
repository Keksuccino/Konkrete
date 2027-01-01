package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.find.TracePaths;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PartResolverTest {

    private static final String HUD = "minecraft:net.minecraft.client.gui.Hud#";

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", textBlock = """
            food | %1$sextractRenderState > %1$sextractFood
            food | %1$sextractPlayerHealth > somemod:HudMixin#wrapFood > %1$sextractFood
            hotbar | somemod:CustomHud#draw > %1$sextractItemHotbar > minecraft:GuiGraphicsExtractor#itemDecorations
            hotbar | %1$sextractItemHotbar > minecraft:GuiGraphicsExtractor#itemDecorations > somemod:ItemMixin#drawDurability
            - | %1$sextractFood > somemod:HudMixin#drawSaturation
            - | %1$sextractItemHotbar > somemod:HudMixin#drawSlots > minecraft:GuiGraphicsExtractor#itemDecorations > othermod:ItemMixin#drawDurability
            - | minecraft:GuiGraphicsExtractor#submit > somemod:GameRendererMixin#drawHud
            """)
    void findsWhatMinecraftDraws(String expected, String path) {
        HudPart part = PartResolver.findVanillaPart(TracePaths.parse(path.formatted(HUD)), 0);
        assertEquals(expected, (part != null) ? part.getId().getPath() : null);
    }

}
