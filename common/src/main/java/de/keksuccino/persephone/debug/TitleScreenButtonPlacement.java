package de.keksuccino.persephone.debug;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps a button below the last row of the main buttons in the title screen. Other mods add buttons and move the ones of Minecraft whenever they want, so the position has to get updated in every frame.
 */
public final class TitleScreenButtonPlacement {

    /** The size of all buttons in the title screen, and the space between them. */
    static final int ROW_WIDTH = 200;
    static final int BUTTON_HEIGHT = 20;
    static final int GAP = 4;
    /** The line at the bottom of the screen with the version and the copyright. */
    static final int BOTTOM_LINE_HEIGHT = 10;
    private static final int TEXT_PADDING = 8;

    private TitleScreenButtonPlacement() {
    }

    public static void update(@NotNull Screen titleScreen, @NotNull AbstractWidget button) {
        List<ScreenRectangle> others = new ArrayList<>();
        for (GuiEventListener listener : titleScreen.children()) {
            // The copyright is also a button
            if ((listener == button) || !(listener instanceof AbstractButton other) || (listener instanceof PlainTextButton) || !other.isVisible()) continue;
            others.add(other.getRectangle());
        }
        ScreenRectangle area = findArea(others, titleScreen.width, titleScreen.height, Minecraft.getInstance().font.width(button.getMessage()) + TEXT_PADDING);
        button.setRectangle(area.width(), area.height(), area.left(), area.top());
    }

    /**
     * @param buttons All other buttons of the screen.
     * @param textWidth How wide the button has to be for its whole text.
     * @return A new row below the last one. If there is no space for it, which happens in small windows, it's next to the last row.
     */
    @NotNull
    static ScreenRectangle findArea(@NotNull List<ScreenRectangle> buttons, int screenWidth, int screenHeight, int textWidth) {
        int rowX = (screenWidth - ROW_WIDTH) / 2;
        ScreenRectangle lastRow = null;
        for (ScreenRectangle button : buttons) {
            // Mods also have buttons in the corners of the screen, and these don't belong to a row
            if ((button.right() <= rowX) || (button.left() >= (rowX + ROW_WIDTH))) continue;
            if ((lastRow == null) || (button.bottom() > lastRow.bottom())) lastRow = button;
        }
        int y = (lastRow != null) ? (lastRow.bottom() + GAP) : (screenHeight / 2);
        if ((lastRow == null) || ((y + BUTTON_HEIGHT) <= (screenHeight - BOTTOM_LINE_HEIGHT))) return new ScreenRectangle(rowX, y, ROW_WIDTH, BUTTON_HEIGHT);
        int right = lastRow.right();
        for (ScreenRectangle button : buttons) {
            if ((button.top() < lastRow.bottom()) && (button.bottom() > lastRow.top())) right = Math.max(right, button.right());
        }
        int x = right + GAP;
        return new ScreenRectangle(x, lastRow.bottom() - BUTTON_HEIGHT, Math.max(BUTTON_HEIGHT, Math.min(textWidth, screenWidth - GAP - x)), BUTTON_HEIGHT);
    }

}
