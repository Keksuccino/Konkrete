package de.keksuccino.persephone.hud.weave;

import de.keksuccino.persephone.hud.trace.HudTrace;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Has methods of all shapes, which {@link HudWeaverTest} changes like the ones of a mod. Every method writes down where it is.
 */
public class SampleDrawings {

    public final List<String> paths = new ArrayList<>();
    public final List<Integer> sites = new ArrayList<>();

    void record() {
        this.paths.add(HudTrace.current().toString().replaceAll("sample:SampleDrawings#", ""));
        this.sites.add(HudTrace.site);
    }

    public void simple(GuiGraphicsExtractor graphics) {
        this.record();
    }

    public int nested(GuiGraphicsExtractor graphics, long size, double scale) {
        this.simple(graphics);
        this.simple(graphics);
        this.record();
        return (int)(size * scale);
    }

    public String branches(GuiGraphicsExtractor graphics, int mode) {
        for (int i = 0; i < 3; i++) {
            long doubled = i * 2L;
            if (doubled == mode) return "loop " + doubled;
        }
        try {
            if (mode > 100) throw new IllegalStateException("big");
            return switch (mode) {
                case 7 -> "seven";
                case 8 -> {
                    this.simple(graphics);
                    yield "eight";
                }
                default -> "default";
            };
        } catch (IllegalStateException ex) {
            return ex.getMessage();
        } finally {
            this.record();
        }
    }

    public static void failing(GuiGraphicsExtractor graphics) {
        throw new IllegalArgumentException("test");
    }

    public void lambda(GuiGraphicsExtractor graphics) {
        Consumer<GuiGraphicsExtractor> drawer = g -> this.record();
        drawer.accept(graphics);
    }

    public void unrelated(@NotNull String text) {
        this.record();
    }

}
