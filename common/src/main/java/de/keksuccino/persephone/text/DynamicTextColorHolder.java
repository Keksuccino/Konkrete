package de.keksuccino.persephone.text;

import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import java.util.function.IntSupplier;

/**
 * Gets added to {@link TextColor} by a mixin. Use {@link DynamicTextColor} instead of this.
 */
@ApiStatus.Internal
public interface DynamicTextColorHolder {

    /**
     * NULL for all normal colors.
     */
    @Nullable
    IntSupplier getDynamicColor_Persephone();

    void setDynamicColor_Persephone(@Nullable IntSupplier color);

}
