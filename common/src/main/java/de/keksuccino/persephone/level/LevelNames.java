package de.keksuccino.persephone.level;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.NotNull;

/**
 * Names for players of things that only have an ID in the game.
 */
public final class LevelNames {

    private LevelNames() {
    }

    /**
     * Minecraft has no names for dimensions, so the ones of its own dimensions come from Persephone. The translation key for all others is {@code dimension.<namespace>.<path>},
     * which many mods use. Without a translation, the name is the ID.
     */
    @NotNull
    public static Component getDimensionName(@NotNull ResourceKey<Level> dimension) {
        if (dimension == Level.OVERWORLD) return Component.translatable("persephone.level.dimension.overworld");
        if (dimension == Level.NETHER) return Component.translatable("persephone.level.dimension.the_nether");
        if (dimension == Level.END) return Component.translatable("persephone.level.dimension.the_end");
        Identifier id = dimension.identifier();
        return Component.translatableWithFallback(Util.makeDescriptionId("dimension", id), id.toString());
    }

    /**
     * Without a translation, the name is the ID.
     */
    @NotNull
    public static Component getBiomeName(@NotNull ResourceKey<Biome> biome) {
        Identifier id = biome.identifier();
        return Component.translatableWithFallback(Util.makeDescriptionId("biome", id), id.toString());
    }

    /**
     * @return The same as {@link #getBiomeName(ResourceKey)}, or an empty text for biomes without an ID, which only exist if a mod creates them while the game runs.
     */
    @NotNull
    public static Component getBiomeName(@NotNull Holder<Biome> biome) {
        return biome.unwrapKey().map(LevelNames::getBiomeName).orElseGet(Component::empty);
    }

}
