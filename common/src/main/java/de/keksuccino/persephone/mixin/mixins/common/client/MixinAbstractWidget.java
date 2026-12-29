package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.rendering.widget.UniqueWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AbstractWidget.class)
public abstract class MixinAbstractWidget implements UniqueWidget {

    @Unique @Nullable private String widgetIdentifier_Persephone;

    @Unique
    @Override
    public AbstractWidget setWidgetIdentifier_Persephone(@Nullable String identifier) {
        this.widgetIdentifier_Persephone = identifier;
        return (AbstractWidget) (Object) this;
    }

    @Unique
    @Nullable
    @Override
    public String getWidgetIdentifier_Persephone() {
        return this.widgetIdentifier_Persephone;
    }

}
