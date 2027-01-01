package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.condition.SimpleCondition;
import de.keksuccino.persephone.item.InventoryUtils;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.player.PlayerUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import org.jetbrains.annotations.NotNull;
import java.util.Collection;
import java.util.Objects;

/**
 * Conditions about the player. They also work on servers, for every player.
 *
 * <p>Clients only know everything about their own player. Servers don't tell them the effects, the attack strength, the permission level, the selected hotbar slot and the inventory of other players, except for what these wear and hold,
 * and also not if they are flying or in powder snow.</p>
 */
final class PlayerConditions {

    private static final Parameter EFFECT = Parameter.builder("effect", ParameterType.LOOKUP).lookup(ParameterLookups.EFFECTS).defaultValue("minecraft:speed").build();
    private static final Parameter HOTBAR_SLOT = Parameter.builder("slot", ParameterType.INTEGER).range(0, 8).defaultValue("0").build();
    private static final Parameter GAME_MODE = createGameModeParameter();
    private static final Parameter PERMISSION_LEVEL = Parameter.builder("level", ParameterType.INTEGER).range(0, 4).defaultValue("2").build();

    private PlayerConditions() {
    }

    static void registerAll() {
        registerMovement();
        registerSurroundings();
        registerRiding();
        registerHealth();
        registerItems();
        registerSettings();
    }

    private static void registerMovement() {
        register(BuiltInCondition.playerBuilder("is_player_running", Player::isSprinting));
        register(BuiltInCondition.playerBuilder("is_player_sneaking", PlayerUtils::isSneaking));
        register(BuiltInCondition.playerBuilder("is_player_swimming", Player::isSwimming));
        register(BuiltInCondition.playerBuilder("is_player_jumping", PlayerUtils::isJumpingOrFalling));
        register(BuiltInCondition.playerBuilder("is_player_flying_with_elytra", Player::isFallFlying));
        register(BuiltInCondition.playerBuilder("is_player_creative_flying", PlayerConditions::isCreativeFlying));
    }

    private static void registerSurroundings() {
        // For the own player of the client, isUnderWater also counts fluids of mods with the tag for water, unlike on servers. isInWater only knows real water on both sides.
        register(BuiltInCondition.playerBuilder("is_player_under_water", player -> player.isInWater() && player.isUnderWater()));
        register(BuiltInCondition.playerBuilder("is_player_in_water", Player::isInWater));
        register(BuiltInCondition.playerBuilder("is_player_in_lava", Player::isInLava));
        register(BuiltInCondition.playerBuilder("is_player_in_fluid", Player::isInLiquid));
        register(BuiltInCondition.playerBuilder("is_player_in_powder_snow", player -> player.isInPowderSnow));
        register(BuiltInCondition.playerBuilder("was_player_in_powder_snow", player -> player.wasInPowderSnow));
        register(BuiltInCondition.playerBuilder("is_player_fully_frozen", Player::isFullyFrozen));
    }

    private static void registerRiding() {
        register(BuiltInCondition.playerBuilder("is_player_riding_entity", Player::isPassenger));
        register(BuiltInCondition.playerBuilder("is_player_riding_jumpable_entity", player -> PlayerUtils.getJumpableMount(player) != null));
        register(BuiltInCondition.playerBuilder("is_player_riding_entity_with_health", PlayerConditions::isRidingEntityWithHealth));
    }

    private static void registerHealth() {
        register(BuiltInCondition.playerBuilder("has_player_absorption_hearts", player -> player.getAbsorptionAmount() > 0.0F));
        register(BuiltInCondition.playerBuilder("is_player_withered", player -> player.hasEffect(MobEffects.WITHER)));
        register(BuiltInCondition.playerBuilder("is_player_poisoned", player -> player.hasEffect(MobEffects.POISON)));
        register(BuiltInCondition.playerBuilder("is_any_effect_active", player -> !player.getActiveEffects().isEmpty()));
        register(BuiltInCondition.playerBuilder("is_effect_active", PlayerConditions::isEffectActive).parameter(EFFECT));
        register(BuiltInCondition.playerBuilder("is_attack_strength_weakened", player -> player.getAttackStrengthScale(0.0F) < 1.0F));
    }

    private static void registerItems() {
        register(BuiltInCondition.playerBuilder("is_player_using_item", Player::isUsingItem).legacyIdentifiers("spiffy_is_player_using_item"));
        register(BuiltInCondition.playerBuilder("is_player_wearing_pumpkin", player -> player.getItemBySlot(EquipmentSlot.HEAD).is(Items.CARVED_PUMPKIN)));
        register(BuiltInCondition.playerBuilder("is_inventory_slot_filled", PlayerConditions::isInventorySlotFilled).parameter(SharedParameters.SLOT));
        register(BuiltInCondition.playerBuilder("is_hotbar_slot_selected", (player, values) -> knowsInventory(player) && Objects.equals(values.getValidInt(HOTBAR_SLOT), player.getInventory().getSelectedSlot())).parameter(HOTBAR_SLOT).legacyIdentifiers("is_hotbar_slot_active"));
    }

    private static void registerSettings() {
        register(BuiltInCondition.playerBuilder("is_player_left_handed", player -> player.getMainArm() == HumanoidArm.LEFT).legacyIdentifiers("is_left_handed"));
        register(BuiltInCondition.playerBuilder("is_game_mode", PlayerConditions::isGameMode).parameter(GAME_MODE).legacyIdentifiers("is_gamemode"));
        register(BuiltInCondition.playerBuilder("has_player_permission_level", PlayerConditions::hasPermissionLevel).parameter(PERMISSION_LEVEL).legacyIdentifiers("fancymenu_loading_requirement_has_player_permission_level"));
    }

    private static void register(@NotNull SimpleCondition.Builder condition) {
        BuiltInCondition.register(condition.build());
    }

    @NotNull
    private static Parameter createGameModeParameter() {
        Parameter.Builder builder = Parameter.builder("game_mode", ParameterType.CHOICE).defaultValue(GameType.CREATIVE.getName());
        for (GameType gameMode : GameType.values()) builder.option(gameMode.getName());
        return builder.build();
    }

    // ---------------------------------------- Checks ----------------------------------------

    /**
     * Mods and servers can also allow this in other game modes. Spectators always fly, so they don't count.
     */
    private static boolean isCreativeFlying(@NotNull Player player) {
        return player.getAbilities().flying && (PlayerUtils.getGameMode(player) != GameType.SPECTATOR);
    }

    /**
     * The same check that the HUD does before it shows the health of the vehicle.
     */
    private static boolean isRidingEntityWithHealth(@NotNull Player player) {
        Entity vehicle = player.getVehicle();
        return (vehicle instanceof LivingEntity) && vehicle.showVehicleHealth();
    }

    private static boolean isEffectActive(@NotNull Player player, @NotNull ParameterValues values) {
        Collection<MobEffectInstance> effects = player.getActiveEffects();
        // That's the case most of the time, and then there is no need to read the ID
        if (effects.isEmpty()) return false;
        Identifier id = Identifier.tryParse(values.getString(EFFECT).strip());
        if (id == null) return false;
        for (MobEffectInstance effect : effects) {
            if (effect.getEffect().is(id)) return true;
        }
        return false;
    }

    private static boolean isInventorySlotFilled(@NotNull Player player, @NotNull ParameterValues values) {
        Integer slot = values.getValidInt(SharedParameters.SLOT);
        if ((slot == null) || ((slot < Inventory.INVENTORY_SIZE) && !knowsInventory(player))) return false;
        return !InventoryUtils.getItem(player.getInventory(), slot).isEmpty();
    }

    /**
     * For other players, the game of the client puts the item in their hand into the first slot and selects it, no matter where it really is. It only knows what they wear and have in their offhand, which has own slots.
     */
    private static boolean knowsInventory(@NotNull Player player) {
        return !player.level().isClientSide() || player.isLocalPlayer();
    }

    private static boolean isGameMode(@NotNull Player player, @NotNull ParameterValues values) {
        GameType gameMode = PlayerUtils.getGameMode(player);
        return (gameMode != null) && gameMode.getName().equals(values.getValidChoice(GAME_MODE));
    }

    private static boolean hasPermissionLevel(@NotNull Player player, @NotNull ParameterValues values) {
        Integer level = values.getValidInt(PERMISSION_LEVEL);
        if (level == null) return false;
        return switch (level) {
            // Everybody has this one, but clients have no permissions at all until the server sends them
            case 0 -> true;
            case 1 -> player.permissions().hasPermission(Permissions.COMMANDS_MODERATOR);
            case 2 -> player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
            case 3 -> player.permissions().hasPermission(Permissions.COMMANDS_ADMIN);
            case 4 -> player.permissions().hasPermission(Permissions.COMMANDS_OWNER);
            default -> false;
        };
    }

}
