package de.keksuccino.persephone.debug;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TitleScreenButtonPlacementTest {

    private static final int TEXT_WIDTH = 104;

    /**
     * The rows of the title screen, like Minecraft places them.
     *
     * @param extraRows Rows that other mods put in between.
     */
    private static List<ScreenRectangle> createButtons(int width, int height, int extraRows) {
        List<ScreenRectangle> buttons = new ArrayList<>();
        int y = (height / 4) + 48;
        for (int i = 0; i < (3 + extraRows); i++) {
            buttons.add(new ScreenRectangle((width / 2) - 100, y, 200, 20));
            y += 24;
        }
        buttons.add(new ScreenRectangle((width / 2) - 100, y, 98, 20));
        buttons.add(new ScreenRectangle((width / 2) + 2, y, 98, 20));
        return buttons;
    }

    @Test
    void itIsARowOfItsOwnBelowTheLastOne() {
        List<ScreenRectangle> buttons = createButtons(960, 540, 0);
        assertEquals(new ScreenRectangle(380, buttons.getLast().bottom() + 4, 200, 20), TitleScreenButtonPlacement.findArea(buttons, 960, 540, TEXT_WIDTH));
    }

    @Test
    void itMovesTogetherWithTheLastRow() {
        ScreenRectangle before = TitleScreenButtonPlacement.findArea(createButtons(960, 540, 0), 960, 540, TEXT_WIDTH);
        ScreenRectangle after = TitleScreenButtonPlacement.findArea(createButtons(960, 540, 2), 960, 540, TEXT_WIDTH);
        assertEquals(before.top() + 48, after.top());
        assertEquals(before.left(), after.left());
    }

    @Test
    void buttonsInTheCornersAreNoRow() {
        List<ScreenRectangle> buttons = createButtons(960, 540, 0);
        ScreenRectangle expected = TitleScreenButtonPlacement.findArea(buttons, 960, 540, TEXT_WIDTH);
        buttons.add(new ScreenRectangle(4, 510, 80, 20));
        buttons.add(new ScreenRectangle(900, 510, 56, 20));
        assertEquals(expected, TitleScreenButtonPlacement.findArea(buttons, 960, 540, TEXT_WIDTH));
    }

    @Test
    void itGoesNextToTheLastRowIfThereIsNoSpaceBelow() {
        List<ScreenRectangle> buttons = createButtons(427, 200, 0);
        // An icon that already is next to the row
        buttons.add(new ScreenRectangle(317, buttons.getLast().top(), 20, 20));
        ScreenRectangle area = TitleScreenButtonPlacement.findArea(buttons, 427, 200, TEXT_WIDTH);
        assertEquals(buttons.getLast().top(), area.top());
        assertEquals(341, area.left());
        assertTrue(area.right() <= 427);
    }

    @Test
    void itWorksWithoutAnyOtherButton() {
        assertEquals(new ScreenRectangle(380, 270, 200, 20), TitleScreenButtonPlacement.findArea(List.of(), 960, 540, TEXT_WIDTH));
    }

}
