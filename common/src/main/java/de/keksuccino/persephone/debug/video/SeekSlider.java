package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.media.video.player.VideoPlayer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the state and the position of the video, and changes the position. While the user drags the handle, the video only goes to key frames, which is fast. Releasing it goes to the exact position.
 */
final class SeekSlider extends AbstractSliderButton {

    private static final double KEY_DISTANCE = 5.0D;

    private final VideoDebugSession session;
    private boolean dragging;

    SeekSlider(int x, int y, int width, @NotNull VideoDebugSession session) {
        super(x, y, width, DEFAULT_HEIGHT, CommonComponents.EMPTY, 0.0D);
        this.session = session;
    }

    @Override
    public void extractWidgetRenderState(@NotNull GuiGraphicsExtractor graphics) {
        VideoPlayer player = this.session.getPlayer();
        double duration = (player != null) ? player.getDuration() : 0.0D;
        this.active = duration > 0.0D;
        if (!this.active) this.dragging = false;
        if (!this.dragging) this.value = this.active ? Math.clamp(player.getCurrentTime() / duration, 0.0D, 1.0D) : 0.0D;
        this.updateMessage();
        super.extractWidgetRenderState(graphics);
    }

    /**
     * @return Where the handle is, in seconds.
     */
    private double getSelectedTime(@NotNull VideoPlayer player) {
        return this.value * player.getDuration();
    }

    @Override
    protected void updateMessage() {
        VideoPlayer player = this.session.getPlayer();
        this.setMessage((player != null) ? createMessage(player, this.dragging ? this.getSelectedTime(player) : player.getCurrentTime()) : Component.translatable("persephone.debug.video.no_video"));
    }

    @NotNull
    private static Component createMessage(@NotNull VideoPlayer player, double time) {
        String duration = (player.getDuration() > 0.0D) ? VideoTexts.formatTime(player.getDuration()) : "?";
        return VideoTexts.getState(player.getState()).append(" | " + VideoTexts.formatTime(time) + " / " + duration);
    }

    @Override
    protected void applyValue() {
        VideoPlayer player = this.session.getPlayer();
        if (player != null) player.seekFast(this.getSelectedTime(player));
    }

    @Override
    public void onClick(@NotNull MouseButtonEvent event, boolean doubleClick) {
        this.dragging = true;
        super.onClick(event, doubleClick);
    }

    @Override
    public void onRelease(@NotNull MouseButtonEvent event) {
        super.onRelease(event);
        VideoPlayer player = this.session.getPlayer();
        if (this.dragging && (player != null)) player.seek(this.getSelectedTime(player));
        this.dragging = false;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        VideoPlayer player = this.session.getPlayer();
        if (!this.canChangeValue || (player == null) || (!event.isLeft() && !event.isRight())) return super.keyPressed(event);
        player.seekBy(event.isLeft() ? -KEY_DISTANCE : KEY_DISTANCE);
        return true;
    }

}
