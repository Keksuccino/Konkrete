package de.keksuccino.persephone.debug;

import de.keksuccino.persephone.debug.video.VideoDebugScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Supplier;

/**
 * Lists everything that can get tried out, see {@link DebugMenu}. Every feature has its own screen.
 */
public final class DebugMenuScreen extends Screen {

    @Nullable
    private final Screen parent;
    private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);

    public DebugMenuScreen(@Nullable Screen parent) {
        super(Component.translatable("persephone.debug.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.layout.removeChildren();
        this.layout.addTitleHeader(this.title, this.font);
        LinearLayout features = this.layout.addToContents(LinearLayout.vertical().spacing(4));
        features.addChild(this.createFeatureButton("persephone.debug.video", () -> new VideoDebugScreen(this)));
        this.layout.addToFooter(Button.builder(CommonComponents.GUI_DONE, button -> this.onClose()).width(Button.BIG_WIDTH).build());
        this.layout.visitWidgets(this::addRenderableWidget);
        this.layout.arrangeElements();
    }

    /**
     * @param key The translation key of the name. The description has the same key with {@code .desc} at the end.
     */
    @NotNull
    private Button createFeatureButton(@NotNull String key, @NotNull Supplier<Screen> screen) {
        return Button.builder(Component.translatable(key), button -> this.minecraft.gui.setScreen(screen.get())).width(Button.BIG_WIDTH).tooltip(Tooltip.create(Component.translatable(key + ".desc"))).build();
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.parent);
    }

}
