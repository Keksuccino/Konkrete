package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.player.ChapterNames;
import de.keksuccino.persephone.media.video.player.VideoPlayer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The chapters of the video. A click on one goes to its start.
 */
final class ChaptersTab extends VideoDebugTab {

    private final List<Button> buttons = new ArrayList<>();
    /** The chapters that the buttons belong to. */
    private List<Chapter> chapters = List.of();
    @Nullable
    private Chapter current;

    ChaptersTab(@NotNull VideoDebugSession session, int width) {
        super("chapters", session, width);
    }

    @Override
    protected void build() {
        this.buttons.clear();
        this.chapters = List.of();
        this.current = null;
        VideoPlayer player = this.session.getPlayer();
        if (player == null) {
            this.addText(Component.translatable(KEY + "no_video"));
            return;
        }
        this.chapters = player.getChapters();
        this.addRow(this.createButton("chapters.previous", player::seekToPreviousChapter), this.createButton("chapters.skip", player::skipChapter), this.createButton("chapters.next", player::seekToNextChapter));
        this.addRow(this.createButton("chapters.add", this.session::addChapter), this.createButton("chapters.remove_all", () -> player.setChapters(List.of())), this.createButton("chapters.reset", () -> player.setChapters(null)));
        if (this.chapters.isEmpty()) this.addText(Component.translatable(KEY + "chapters.empty"));
        for (Chapter chapter : this.chapters) {
            Button button = Button.builder(createLabel(chapter, false), ignored -> player.seekToChapter(chapter)).tooltip(Tooltip.create(createDetails(chapter))).build();
            this.buttons.add(button);
            this.addRow(button);
        }
    }

    @NotNull
    private static Component createLabel(@NotNull Chapter chapter, boolean current) {
        // Shows which chapters are inside of others
        MutableComponent label = Component.literal("> ".repeat(chapter.level()) + VideoTexts.formatTime(chapter.startSeconds()) + "  ").append(ChapterNames.get(chapter));
        return current ? label.withStyle(ChatFormatting.YELLOW) : label;
    }

    @NotNull
    private static Component createDetails(@NotNull Chapter chapter) {
        List<Component> lines = new ArrayList<>();
        lines.add(VideoTexts.line("number", Integer.toString(chapter.number())));
        lines.add(VideoTexts.line("level", Integer.toString(chapter.level())));
        lines.add(VideoTexts.line("start", VideoTexts.formatTime(chapter.startSeconds())));
        lines.add(VideoTexts.line("end", (chapter.endNanos() == Chapter.UNKNOWN_END) ? VideoTexts.getNotSpecified() : Component.literal(VideoTexts.formatTime(chapter.endSeconds()))));
        lines.add(VideoTexts.line("type", VideoTexts.getName("chapter_type", chapter.type())));
        for (Chapter.Name name : chapter.names()) {
            lines.add(VideoTexts.line("name", name.text() + ((name.language() != null) ? (" (" + name.language() + ")") : "")));
        }
        return CommonComponents.joinLines(lines);
    }

    @Override
    @NotNull
    protected Object getContentKey() {
        VideoPlayer player = this.session.getPlayer();
        return (player != null) ? List.of(player, player.getChapters()) : List.of();
    }

    @Override
    protected void update() {
        VideoPlayer player = this.session.getPlayer();
        Chapter chapter = (player != null) ? player.getChapter() : null;
        if (chapter == this.current) return;
        this.current = chapter;
        for (int i = 0; i < this.buttons.size(); i++) this.buttons.get(i).setMessage(createLabel(this.chapters.get(i), this.chapters.get(i).equals(chapter)));
    }

}
