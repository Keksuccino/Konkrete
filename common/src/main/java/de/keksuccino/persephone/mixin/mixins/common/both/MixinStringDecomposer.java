package de.keksuccino.persephone.mixin.mixins.common.both;

import com.llamalad7.mixinextras.sugar.Local;
import de.keksuccino.persephone.text.CustomFormattingCodes;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringDecomposer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(StringDecomposer.class)
public class MixinStringDecomposer {

    /**
     * @reason Applies the formatting codes that mods registered in {@link CustomFormattingCodes}.
     * This changes the current style right before vanilla looks up the code. Vanilla doesn't know the custom ones, so it skips them and continues with the changed style.
     * Don't change the result of the lookup instead: Other mods can replace that call without running the original one. This hook runs in any case and has no state,
     * so it also works in multiple threads at once.
     */
    @ModifyVariable(method = "iterateFormatted(Ljava/lang/String;ILnet/minecraft/network/chat/Style;Lnet/minecraft/network/chat/Style;Lnet/minecraft/util/FormattedCharSink;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/ChatFormatting;getByCode(C)Lnet/minecraft/ChatFormatting;"), ordinal = 2)
    private static Style modify_style_Persephone(Style style, @Local(ordinal = 1) char code) {
        return CustomFormattingCodes.apply(code, style);
    }

}
