package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.Map;

@Mixin(ClientLanguage.class)
public interface AccessorMixinClientLanguage {

    @Accessor("storage") Map<String, String> get_storage_Persephone();

}
