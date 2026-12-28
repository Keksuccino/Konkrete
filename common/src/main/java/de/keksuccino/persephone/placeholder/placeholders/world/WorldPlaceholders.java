package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.level.LevelNames;
import de.keksuccino.persephone.level.LocalLevels;
import de.keksuccino.persephone.level.raid.ActiveRaid;
import de.keksuccino.persephone.level.raid.RaidSnapshot;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinAbstractContainerScreen;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
import de.keksuccino.persephone.placeholder.PlaceholderRegistry;
import de.keksuccino.persephone.placeholder.placeholders.world.WorldValuePlaceholder.PlayerNumber;
import de.keksuccino.persephone.player.CameraMovement;
import de.keksuccino.persephone.player.HudInfo;
import de.keksuccino.persephone.player.PlayerUtils;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.StringJoiner;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

/**
 * All placeholders about the current world, its player, and the worlds in the saves folder. Only for the client.
 */
public final class WorldPlaceholders {

    /** The game has no constants for these two. */
    private static final int MAX_ARMOR = 20;
    private static final int MAX_FOOD_LEVEL = 20;

    private WorldPlaceholders() {
    }

    public static void registerAll() {
        registerPlayer();
        registerMount();
        registerMovement();
        registerItems();
        registerHud();
        registerRaid();
        registerLevel();
        registerSaves();
    }

    private static void registerPlayer() {
        registerWithMax("current_player_health", LocalPlayer::getHealth, "max_player_health", LocalPlayer::getMaxHealth, "current_player_health_percent");
        registerWithMax("current_player_absorption_health", LocalPlayer::getAbsorptionAmount, "max_player_absorption_health", LocalPlayer::getMaxAbsorption, "current_player_absorption_health_percent");
        registerWithMax("current_player_hunger", player -> player.getFoodData().getFoodLevel(), "max_player_hunger", player -> MAX_FOOD_LEVEL, "current_player_hunger_percent");
        registerWithMax("current_player_armor", LocalPlayer::getArmorValue, "max_player_armor", player -> MAX_ARMOR, "current_player_armor_percent");
        registerWithMax("current_player_oxygen", LocalPlayer::getAirSupply, "max_player_oxygen", LocalPlayer::getMaxAirSupply, "current_player_oxygen_percent");
        PlaceholderRegistry.register(WorldValuePlaceholder.decimal("current_player_hunger_saturation", player -> player.getFoodData().getSaturationLevel()));
        PlaceholderRegistry.register(WorldValuePlaceholder.decimal("player_armor_toughness", player -> (float) player.getAttributeValue(Attributes.ARMOR_TOUGHNESS)));
        PlaceholderRegistry.register(WorldValuePlaceholder.decimal("current_player_exp", player -> player.totalExperience));
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("current_player_exp_progress", player -> (int) (player.experienceProgress * 100)));
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("current_player_level", player -> player.experienceLevel));
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("player_attack_strength", player -> (int) (player.getAttackStrengthScale(0.0F) * 100.0F)));
        PlaceholderRegistry.register(WorldValuePlaceholder.decimal("player_item_use_progress_fm", PlayerUtils::getItemUseProgress));
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("effects_count", player -> player.getActiveEffects().size()));
        PlaceholderRegistry.register(new ActiveEffectPlaceholder());
        PlaceholderRegistry.register(WorldValuePlaceholder.text("player_gamemode", player -> getGameMode()));
    }

    private static void registerMount() {
        registerWithMax("current_mount_health", player -> getMountValue(player, LivingEntity::getHealth), "max_mount_health", player -> getMountValue(player, LivingEntity::getMaxHealth), "current_mount_health_percent");
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("current_mount_jump_meter", player -> (player.jumpableVehicle() != null) ? (int) (player.getJumpRidingScale() * 100.0F) : 0));
    }

    private static void registerMovement() {
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("player_x_coordinate", player -> player.blockPosition().getX()));
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("player_y_coordinate", player -> player.blockPosition().getY()));
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("player_z_coordinate", player -> player.blockPosition().getZ()));
        PlaceholderRegistry.register(WorldValuePlaceholder.text("player_view_direction", player -> player.getDirection().getName()));
        registerClientState("player_position_delta_x_fm", () -> String.valueOf(CameraMovement.getDeltaX()));
        registerClientState("player_position_delta_y_fm", () -> String.valueOf(CameraMovement.getDeltaY()));
        registerClientState("player_position_delta_z_fm", () -> String.valueOf(CameraMovement.getDeltaZ()));
        registerClientState("camera_rotation_x_fm", () -> getCameraRotation(Entity::getXRot));
        registerClientState("camera_rotation_y_fm", () -> getCameraRotation(Entity::getYRot));
        registerClientState("camera_rotation_delta_x_fm", () -> String.valueOf(CameraMovement.getDeltaPitch()));
        registerClientState("camera_rotation_delta_y_fm", () -> String.valueOf(CameraMovement.getDeltaYaw()));
    }

    private static void registerItems() {
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("active_hotbar_slot", player -> player.getInventory().getSelectedSlot()));
        PlaceholderRegistry.register(new InventorySlotPlaceholder("slot_item", "", InventorySlotPlaceholder::getItemKey));
        PlaceholderRegistry.register(new InventorySlotPlaceholder("slot_item_count", "0", InventorySlotPlaceholder::getCount));
        PlaceholderRegistry.register(new InventorySlotPlaceholder("inventory_slot_food_point_restore_amount", "0.0", InventorySlotPlaceholder::getFoodPoints));
        PlaceholderRegistry.register(new SlotItemDurabilityPlaceholder());
        PlaceholderRegistry.register(new SlotItemDisplayNamePlaceholder());
        PlaceholderRegistry.register(new InventoryItemCountPlaceholder());
        PlaceholderRegistry.register(WorldValuePlaceholder.text("hovered_inventory_item", player -> getHoveredItem()));
        PlaceholderRegistry.register(new ItemCategoryPlaceholder());
    }

    private static void registerHud() {
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("boss_count", player -> HudInfo.getBossBars().size()));
        PlaceholderRegistry.register(new BossNamePlaceholder());
        PlaceholderRegistry.register(new CurrentBossHealthPlaceholder());
        PlaceholderRegistry.register(new CurrentTitlePlaceholder());
        registerClientState("action_bar_message_fm", WorldPlaceholders::getActionBarMessage);
        registerClientState("action_bar_message_time_fm", () -> String.valueOf(HudInfo.getActionBarTicks()));
        registerClientState("highlighted_item_time_fm", () -> String.valueOf(HudInfo.getHighlightedItemTicks()));
    }

    private static void registerRaid() {
        registerRaidValue("active_raid_total_waves", "0", raid -> String.valueOf(raid.totalWaves()));
        registerRaidValue("active_raid_current_wave", "0", raid -> String.valueOf(raid.currentWave()));
        registerRaidValue("active_raid_remaining_waves", "0", raid -> String.valueOf(raid.remainingWaves()));
        registerRaidValue("active_raid_alive_raiders_count", "0", raid -> String.valueOf(raid.raiders().size()));
        registerRaidValue("active_raid_alive_raiders_list", "", WorldPlaceholders::joinRaiders);
    }

    private static void registerLevel() {
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("game_time", player -> player.level().getGameTime()));
        PlaceholderRegistry.register(WorldValuePlaceholder.wholeNumber("world_daytime", player -> player.level().getDefaultClockTime()));
        PlaceholderRegistry.register(WorldDayTimePlaceholder.hour());
        PlaceholderRegistry.register(WorldDayTimePlaceholder.minute());
        PlaceholderRegistry.register(WorldValuePlaceholder.text("world_difficulty", player -> player.level().getDifficulty().getSerializedName()));
        PlaceholderRegistry.register(new LevelNamePlaceholder<>("current_dimension", player -> player.level().dimension(), LevelNames::getDimensionName));
        PlaceholderRegistry.register(new LevelNamePlaceholder<>("current_biome", player -> player.level().getBiome(player.blockPosition()).unwrapKey().orElse(null), LevelNames::getBiomeName));
        PlaceholderRegistry.register(WorldValuePlaceholder.text("current_world_seed", player -> getSeed()));
        PlaceholderRegistry.register(WorldValuePlaceholder.text("current_server_ip", WorldPlaceholders::getServerAddress));
        PlaceholderRegistry.register(new WorldPlayersListPlaceholder());
        PlaceholderRegistry.register(new GameruleValuePlaceholder());
    }

    private static void registerSaves() {
        PlaceholderRegistry.register(new ClientStatePlaceholder("level_save_count", PlaceholderCategory.WORLD, true, () -> String.valueOf(LocalLevels.count())));
        PlaceholderRegistry.register(new LevelSaveNamesPlaceholder());
        PlaceholderRegistry.register(new LevelSaveDataPlaceholder());
    }

    private static void registerWithMax(@NotNull String id, @NotNull PlayerNumber value, @NotNull String maxId, @NotNull PlayerNumber max, @NotNull String percentageId) {
        PlaceholderRegistry.register(WorldValuePlaceholder.decimal(id, value));
        PlaceholderRegistry.register(WorldValuePlaceholder.decimal(maxId, max));
        PlaceholderRegistry.register(WorldValuePlaceholder.percentage(percentageId, value, max));
    }

    private static void registerClientState(@NotNull String id, @NotNull Supplier<String> value) {
        PlaceholderRegistry.register(new ClientStatePlaceholder(id, PlaceholderCategory.WORLD, false, value));
    }

    private static void registerRaidValue(@NotNull String id, @NotNull String fallback, @NotNull Function<RaidSnapshot, String> value) {
        PlaceholderRegistry.register(new ClientStatePlaceholder(id, PlaceholderCategory.WORLD, true, () -> {
            RaidSnapshot raid = ActiveRaid.get();
            return (raid != null) ? value.apply(raid) : fallback;
        }));
    }

    // ---------------------------------------- Values ----------------------------------------

    private static float getMountValue(@NotNull LocalPlayer player, @NotNull ToDoubleFunction<LivingEntity> value) {
        LivingEntity mount = PlayerUtils.getMount(player);
        return (mount != null) ? (float) value.applyAsDouble(mount) : 0.0F;
    }

    @Nullable
    private static String getGameMode() {
        MultiPlayerGameMode gameMode = Minecraft.getInstance().gameMode;
        return (gameMode != null) ? gameMode.getPlayerMode().getName() : null;
    }

    @NotNull
    private static String getCameraRotation(@NotNull ToDoubleFunction<Entity> rotation) {
        Entity camera = Minecraft.getInstance().getCameraEntity();
        return (camera != null) ? String.valueOf(Mth.wrapDegrees((float) rotation.applyAsDouble(camera))) : "0";
    }

    @Nullable
    private static String getHoveredItem() {
        if (!(Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen)) return null;
        SlotWidget slot = ((AccessorMixinAbstractContainerScreen) screen).invoke_getHoveredSlot_Persephone();
        return ((slot != null) && slot.slot().hasItem()) ? InventorySlotPlaceholder.getItemKey(slot.slot().getItem()) : null;
    }

    @NotNull
    private static String getActionBarMessage() {
        Component message = HudInfo.getActionBarMessage();
        if (message == null) return "";
        ClientLevel level = Minecraft.getInstance().level;
        return ComponentConverter.toJson(message, (level != null) ? level.registryAccess() : null);
    }

    @NotNull
    static String joinRaiders(@NotNull RaidSnapshot raid) {
        StringJoiner raiders = new StringJoiner(",");
        for (RaidSnapshot.Raider raider : raid.raiders()) raiders.add(raider.type() + "#" + raider.uuid());
        return raiders.toString();
    }

    /**
     * Servers never tell their seed.
     */
    @Nullable
    private static String getSeed() {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        return (server != null) ? String.valueOf(server.getWorldGenSettings().options().seed()) : null;
    }

    @Nullable
    private static String getServerAddress(@NotNull LocalPlayer player) {
        ServerData server = player.connection.getServerData();
        return (server != null) ? server.ip : null;
    }

}
