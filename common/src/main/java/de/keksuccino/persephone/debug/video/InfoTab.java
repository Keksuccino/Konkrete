package de.keksuccino.persephone.debug.video;

import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Everything that the player and the file tell about the video.
 */
final class InfoTab extends VideoDebugTab {

    /** Numbers that change faster can't get read. */
    private static final int UPDATE_TICKS = 4;

    private MultiLineTextWidget text;
    private int updateDelay;

    InfoTab(@NotNull VideoDebugSession session, int width) {
        super("info", session, width);
    }

    @Override
    protected void build() {
        this.addRow(this.createButton("info.copy", () -> this.minecraft.keyboardHandler.setClipboard(this.createText().getString())));
        this.text = this.addText(this.createText());
    }

    @NotNull
    private Component createText() {
        return joinLines(VideoReport.create(this.session));
    }

    @Override
    @NotNull
    protected Object getContentKey() {
        return List.of();
    }

    @Override
    protected void update() {
        if (--this.updateDelay > 0) return;
        this.updateDelay = UPDATE_TICKS;
        int height = this.text.getHeight();
        this.text.setMessage(this.createText());
        if (this.text.getHeight() != height) this.arrange();
    }

}
