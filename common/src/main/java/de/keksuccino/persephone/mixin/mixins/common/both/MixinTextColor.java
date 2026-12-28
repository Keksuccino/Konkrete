package de.keksuccino.persephone.mixin.mixins.common.both;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import de.keksuccino.persephone.text.DynamicTextColorHolder;
import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import java.util.function.IntSupplier;

@Mixin(TextColor.class)
public class MixinTextColor implements DynamicTextColorHolder {

    @Unique @Nullable private IntSupplier dynamicColor_Persephone;

    /** @reason Text keeps its color objects as long as it exists, so colors can only change over time if the objects return something different. */
    @ModifyExpressionValue(method = {"getValue", "formatValue"}, at = @At(value = "FIELD", target = "Lnet/minecraft/network/chat/TextColor;value:I", opcode = Opcodes.GETFIELD))
    private int modify_value_Persephone(int value) {
        return (this.dynamicColor_Persephone != null) ? (this.dynamicColor_Persephone.getAsInt() & 0xFFFFFF) : value;
    }

    /** @reason Vanilla merges text parts with equal styles, so without this, white text next to a dynamic color could take over that color, or the other way around. */
    @ModifyReturnValue(method = "equals", at = @At("RETURN"))
    private boolean modify_equals_Persephone(boolean equal, Object other) {
        return equal && (((DynamicTextColorHolder)other).getDynamicColor_Persephone() == this.dynamicColor_Persephone);
    }

    @Unique
    @Override
    @Nullable
    public IntSupplier getDynamicColor_Persephone() {
        return this.dynamicColor_Persephone;
    }

    @Unique
    @Override
    public void setDynamicColor_Persephone(@Nullable IntSupplier color) {
        this.dynamicColor_Persephone = color;
    }

}
