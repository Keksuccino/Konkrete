package de.keksuccino.persephone.hud;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PartNamesTest {

    @ParameterizedTest
    @CsvSource({"hud,StarHUD", "hud_2,StarHUD 2", "fps,FPS", "armor_hud,Armor HUD", "toughness_level/right,Toughness Level Right", "bars/mana/left,Mana Left", "right,Right", "bars/hud-layer.left,HUD Layer Left", "bars/hud,StarHUD", "hud_element_widget,HUD Element Widget", "coins,Coins", "___,___"})
    void idsBecomeReadable(String path, String name) {
        assertEquals(name, PartNames.makeReadable(path, () -> "StarHUD"));
    }

}
