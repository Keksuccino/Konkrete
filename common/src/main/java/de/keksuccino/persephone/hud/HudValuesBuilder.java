package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.rendering.transform.GuiAnchor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Creates {@link HudChange.Values} that are only different in some points from other ones. */
final class HudValuesBuilder {

    @Nullable
    HudChange.Place place;
    float offsetX;
    float offsetY;
    float scaleX;
    float scaleY;
    float rotation;
    float verticalTilt;
    float horizontalTilt;
    float opacity;
    int tint;
    @Nullable
    Boolean visible;
    @Nullable
    GuiAnchor pivot;
    boolean keepOnScreen;
    @Nullable
    HudChange.Order order;

    HudValuesBuilder(@NotNull HudChange.Values values) {
        this.place = values.place();
        this.offsetX = values.offsetX();
        this.offsetY = values.offsetY();
        this.scaleX = values.scaleX();
        this.scaleY = values.scaleY();
        this.rotation = values.rotation();
        this.verticalTilt = values.verticalTilt();
        this.horizontalTilt = values.horizontalTilt();
        this.opacity = values.opacity();
        this.tint = values.tint();
        this.visible = values.visible();
        this.pivot = values.pivot();
        this.keepOnScreen = values.keepOnScreen();
        this.order = values.order();
    }

    @NotNull
    HudChange.Values build() {
        return new HudChange.Values(this.place, this.offsetX, this.offsetY, this.scaleX, this.scaleY, this.rotation, this.verticalTilt, this.horizontalTilt, this.opacity, this.tint, this.visible, this.pivot, this.keepOnScreen, this.order);
    }

}
