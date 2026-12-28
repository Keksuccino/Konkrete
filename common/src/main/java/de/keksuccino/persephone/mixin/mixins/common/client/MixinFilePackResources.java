package de.keksuccino.persephone.mixin.mixins.common.client;

import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(FilePackResources.class)
public class MixinFilePackResources {

    /**
     * @reason Makes it possible to list all files of a namespace. Without this, the prefix for an empty directory ends with two slashes, so no file matches it.
     */
    @ModifyVariable(method = "listResources", at = @At("STORE"), name = "prefix")
    private String modify_prefix_in_listResources_Persephone(String prefix, PackType type, String namespace, String directory, PackResources.ResourceOutput output) {
        return (directory.isEmpty() && prefix.endsWith("//")) ? prefix.substring(0, prefix.length() - 1) : prefix;
    }

}
