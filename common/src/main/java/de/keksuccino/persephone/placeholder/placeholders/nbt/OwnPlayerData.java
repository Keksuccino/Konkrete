package de.keksuccino.persephone.placeholder.placeholders.nbt;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.NotNull;

import java.util.Set;

/**
 * What players can read of their own data without permission.
 *
 * <p>Minecraft never sends the NBT data of players to them, and it contains things they must not know: {@code XpSeed} predicts the next enchantments, {@code last_hurt_by_mob} and {@code Brain} tell about
 * other entities, {@code RootVehicle} and {@code Passengers} contain the whole data of other entities, and {@code Tags}, {@code data} and everything of mods can be secrets of the server. So this only
 * lets things through that the client already knows, or that are harmless because they only are about the player. Never add anything here without checking what it contains.</p>
 */
final class OwnPlayerData {

    private static final Set<String> READABLE_KEYS = Set.of(
            // Entity
            "Pos", "Motion", "Rotation", "fall_distance", "Fire", "Air", "OnGround", "Invulnerable", "PortalCooldown", "invulnerable_time", "UUID", "CustomName", "CustomNameVisible", "Silent",
            "NoGravity", "Glowing", "TicksFrozen", "HasVisualFire", "Dimension", "DataVersion",
            // Living entity
            "Health", "HurtTime", "DeathTime", "AbsorptionAmount", "attributes", "active_effects", "FallFlying", "sleeping_pos", "SleepTimer",
            // Items, which the client gets with all of their components
            "Inventory", "EnderItems", "equipment", "SelectedItem", "SelectedItemSlot",
            // Player
            "XpP", "XpLevel", "XpTotal", "Score", "foodLevel", "foodSaturationLevel", "foodExhaustionLevel", "foodTickTimer", "abilities", "playerGameType", "previousPlayerGameType", "recipeBook",
            "LastDeathLocation", "respawn"
    );

    private OwnPlayerData() {
    }

    /**
     * @param data The full data of the player, which doesn't get changed.
     */
    @NotNull
    static CompoundTag filter(@NotNull CompoundTag data) {
        CompoundTag readable = new CompoundTag();
        for (String key : READABLE_KEYS) {
            Tag tag = data.get(key);
            if (tag != null) readable.put(key, tag);
        }
        return readable;
    }

}
