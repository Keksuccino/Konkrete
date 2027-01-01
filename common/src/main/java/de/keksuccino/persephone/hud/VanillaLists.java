package de.keksuccino.persephone.hud;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Knows which entry of a list Minecraft draws right now. Every effect and every boss bar is a part of its own, but there is only one piece of code for all of them.
 */
final class VanillaLists {

    private static final String EFFECTS = "effects";
    private static final String BOSS_BARS = "boss_bars";

    private static final Map<Holder<MobEffect>, HudPart> EFFECT_PARTS = new IdentityHashMap<>();
    /** The IDs of boss bars are random numbers, so their place is the only thing that stays the same. */
    private static final List<HudPart> BOSS_BAR_PARTS = new ArrayList<>();

    @Nullable
    private static HudPart effectPart;
    private static int bossBarFrame;
    private static int bossBarCount;
    @Nullable
    private static HudPart bossBarPart;

    private VanillaLists() {
    }

    static void onEffect(@NotNull Holder<MobEffect> effect) {
        effectPart = EFFECT_PARTS.computeIfAbsent(effect, VanillaLists::createEffectPart);
    }

    /**
     * @return NULL if the effect has no ID.
     */
    @Nullable
    private static HudPart createEffectPart(@NotNull Holder<MobEffect> effect) {
        ResourceKey<MobEffect> key = effect.unwrapKey().orElse(null);
        if (key == null) return null;
        Identifier id = key.identifier();
        // Only effects of mods need their namespace, which keeps the normal IDs short
        String name = id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) ? id.getPath() : id.getNamespace() + "/" + id.getPath();
        HudPart part = PartRegistry.create(Identifier.withDefaultNamespace(EFFECTS + "/" + name), HudPart.Origin.VANILLA, VanillaHudParts.EFFECTS);
        part.state.givenName = effect.value().getDisplayName();
        return part;
    }

    /**
     * Creates an entry that was there in an earlier session.
     *
     * @return False if it's something else.
     */
    static boolean createKnown(@NotNull Identifier id) {
        if (!id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) return false;
        if (id.getPath().startsWith(EFFECTS + "/")) PartRegistry.create(id, HudPart.Origin.VANILLA, VanillaHudParts.EFFECTS);
        else if (id.getPath().startsWith(BOSS_BARS + "/")) PartRegistry.create(id, HudPart.Origin.VANILLA, VanillaHudParts.BOSS_BARS);
        else return false;
        return true;
    }

    static void onBossBar() {
        int frame = HudEngine.getFrame();
        if (bossBarFrame != frame) {
            bossBarFrame = frame;
            bossBarCount = 0;
        }
        if (bossBarCount == BOSS_BAR_PARTS.size()) BOSS_BAR_PARTS.add(createBossBarPart(bossBarCount + 1));
        bossBarPart = BOSS_BAR_PARTS.get(bossBarCount);
        bossBarCount++;
    }

    @NotNull
    private static HudPart createBossBarPart(int number) {
        HudPart part = PartRegistry.create(Identifier.withDefaultNamespace(BOSS_BARS + "/" + number), HudPart.Origin.VANILLA, VanillaHudParts.BOSS_BARS);
        part.state.givenName = Component.translatable("hud_part.minecraft.boss_bars.entry", number);
        return part;
    }

    /**
     * Returns the part for the current entry, if the part is a list. Returns the part itself for everything else.
     */
    @NotNull
    static PartState getEntry(@NotNull PartState state) {
        HudPart entry = null;
        if (state.part == VanillaHudParts.EFFECTS) entry = effectPart;
        else if (state.part == VanillaHudParts.BOSS_BARS) entry = bossBarPart;
        return (entry != null) ? entry.state : state;
    }

}
