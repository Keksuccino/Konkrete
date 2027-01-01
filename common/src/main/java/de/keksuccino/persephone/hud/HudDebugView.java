package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.rendering.GuiFills;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.debug.DebugEntryCategory;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.client.gui.components.debug.DebugScreenEntryList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Draws a frame with the ID around every part of the HUD, and shows everything about the part below the mouse. This is for developers who want to see if Persephone recognizes their mod, or who need an ID. It's
 * one of the debug options of Minecraft (F3 + F6), and called {@code hud_parts} there.
 */
@ApiStatus.Internal
public final class HudDebugView implements DebugScreenEntry {

    public static final ResourceKey<DebugScreenEntry> KEY = ResourceKey.create(ClientRegistries.DEBUG_SCREEN_ENTRY, Identifier.fromNamespaceAndPath("persephone", "hud_parts"));

    private static final String TRANSLATION_PREFIX = "persephone.hud.debug.";
    private static final int TEXT_COLOR = 0xFFFFFFFF;
    private static final int BACKGROUND_COLOR = 0xE0101018;
    private static final float LABEL_SCALE = 0.5F;
    private static final int PADDING = 4;
    private static final int MOUSE_DISTANCE = 10;
    private static final int LINE_HEIGHT = 10;
    private static final int FRAMES_BETWEEN_SUGGESTIONS = 60;

    /** Everything happens in the HUD itself, so the debug screen shows no text for it. */
    @Override
    public void display(DebugScreenDisplayer displayer, @Nullable Level level, @Nullable LevelChunk clientChunk, @Nullable LevelChunk serverChunk) {
    }

    /** It shows nothing about the world, so servers have no reason to forbid it. */
    @Override
    public boolean isAllowed(boolean reducedDebugInfo) {
        return true;
    }

    @Override
    public DebugEntryCategory category() {
        return DebugEntryCategory.RENDERER;
    }

    static boolean isOn() {
        return Minecraft.getInstance().debugEntries.isCurrentlyEnabled(KEY);
    }

    /**
     * True if the debug screen has nothing to show, because this is the only thing that is turned on.
     */
    public static boolean isOnlyDebugOption() {
        DebugScreenEntryList entries = Minecraft.getInstance().debugEntries;
        return isOn() && !entries.isOverlayVisible() && (entries.getCurrentlyEnabled().size() == 1);
    }

    static void draw(@NotNull GuiGraphicsExtractor graphics) {
        if ((HudEngine.getFrame() % FRAMES_BETWEEN_SUGGESTIONS) == 0) HudFileSuggestions.update();
        Minecraft minecraft = Minecraft.getInstance();
        for (HudPart part : HudParts.getAll()) if (part.state.hasOwnContent() && part.isVisible() && !part.isFullscreen()) drawFrame(graphics, minecraft.font, part);
        // While the player looks around, the mouse is always in the center
        HudPart hovered = minecraft.mouseHandler.isMouseGrabbed() ? null : HudParts.getAt(graphics.mouseX(), graphics.mouseY());
        if (hovered != null) drawInfo(graphics, minecraft.font, describe(hovered));
    }

    private static void drawFrame(@NotNull GuiGraphicsExtractor graphics, @NotNull Font font, @NotNull HudPart part) {
        PartLayout layout = part.state.getLayout();
        if (layout == null) return;
        int color = getColor(part);
        GuiArea area = part.state.getOriginalAreaOrNothing();
        float thicknessX = 1.0F / Math.max(0.01F, Math.abs(layout.totalScaleX));
        float thicknessY = 1.0F / Math.max(0.01F, Math.abs(layout.totalScaleY));
        graphics.pose().pushMatrix();
        graphics.pose().mul(layout.matrix);
        GuiFills.fill(graphics, area.x(), area.y(), area.right(), area.y() + thicknessY, color);
        GuiFills.fill(graphics, area.x(), area.bottom() - thicknessY, area.right(), area.bottom(), color);
        GuiFills.fill(graphics, area.x(), area.y(), area.x() + thicknessX, area.bottom(), color);
        GuiFills.fill(graphics, area.right() - thicknessX, area.y(), area.right(), area.bottom(), color);
        graphics.pose().popMatrix();

        GuiArea finalArea = layout.getArea();
        String id = part.getId().toString();
        float labelHeight = font.lineHeight * LABEL_SCALE;
        float x = Math.clamp(finalArea.x(), 0.0F, Math.max(0.0F, graphics.guiWidth() - (font.width(id) * LABEL_SCALE)));
        float y = (finalArea.y() >= labelHeight) ? finalArea.y() - labelHeight : finalArea.y() + 1.0F;
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y).scale(LABEL_SCALE, LABEL_SCALE);
        graphics.fill(-1, -1, font.width(id) + 1, font.lineHeight, BACKGROUND_COLOR);
        graphics.text(font, id, 0, 0, color, false);
        graphics.pose().popMatrix();
    }

    private static int getColor(@NotNull HudPart part) {
        return switch (part.getOrigin()) {
            case ADDED, HUD_FILE -> 0xFF5CE08A;
            case HUD_LAYER -> 0xFF6CB6FF;
            case GUESSED -> 0xFFFFB347;
            case VANILLA -> 0xFFB8B8C4;
            case null -> 0xFFB8B8C4;
        };
    }

    // ---------------------------------------- Info ----------------------------------------

    @NotNull
    private static List<Component> describe(@NotNull HudPart part) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(part.getDisplayName()).withStyle(ChatFormatting.BOLD));
        lines.add(Component.literal(part.getId().toString()).withStyle(ChatFormatting.GRAY));
        lines.add(translate("mod", part.getDrawingModId()));
        HudPart.Origin origin = part.getOrigin();
        if (origin != null) lines.add(translate("origin", translate("origin." + origin.name().toLowerCase(Locale.ROOT))));
        if (part.getParent() != null) lines.add(translate("parent", part.getParent().getId().toString()));
        for (String method : HudFileSuggestions.findMethods(part)) lines.add(translate("drawn_by", method));
        GuiArea area = part.getLastBounds();
        GuiArea originalArea = part.state.getOriginalArea();
        if (area != null) lines.add(translate("area", area));
        if ((originalArea != null) && part.state.isChanged()) lines.add(translate("original_area", originalArea));
        List<String> changes = part.getChanges().stream().filter(change -> change.getActive() != null).map(change -> change.getId().toString()).distinct().toList();
        if (!changes.isEmpty()) lines.add(translate("changed_by", String.join(", ", changes)));
        String suggestion = HudFileSuggestions.getFile(part.getDrawingModId());
        if (suggestion != null) lines.add(translate("suggestion", suggestion));
        return lines;
    }

    @NotNull
    private static Component translate(@NotNull String key, @NotNull Object... arguments) {
        return Component.translatable(TRANSLATION_PREFIX + key, arguments);
    }

    @NotNull
    private static Component translate(@NotNull String key, @NotNull GuiArea area) {
        return translate(key, Math.round(area.x()), Math.round(area.y()), Math.round(area.width()), Math.round(area.height()));
    }

    private static void drawInfo(@NotNull GuiGraphicsExtractor graphics, @NotNull Font font, @NotNull List<Component> lines) {
        int width = lines.stream().mapToInt(font::width).max().orElse(0) + (PADDING * 2);
        int height = (lines.size() * LINE_HEIGHT) + (PADDING * 2) - 1;
        // Next to the mouse, and on its other side if there is no space
        int x = graphics.mouseX() + MOUSE_DISTANCE;
        if ((x + width) > graphics.guiWidth()) x = Math.max(0, graphics.mouseX() - MOUSE_DISTANCE - width);
        int y = Math.clamp(graphics.mouseY(), 0, Math.max(0, graphics.guiHeight() - height));
        graphics.nextStratum();
        graphics.fill(x, y, x + width, y + height, BACKGROUND_COLOR);
        for (int i = 0; i < lines.size(); i++) graphics.text(font, lines.get(i), x + PADDING, y + PADDING + (i * LINE_HEIGHT), TEXT_COLOR, false);
    }

}
