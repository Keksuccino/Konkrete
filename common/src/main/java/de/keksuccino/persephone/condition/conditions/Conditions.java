package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.condition.ConditionInstance;
import de.keksuccino.persephone.condition.ConditionRegistry;
import de.keksuccino.persephone.condition.NumberComparison;
import de.keksuccino.persephone.condition.TextComparison;
import de.keksuccino.persephone.level.StructurePrecision;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.platform.Services;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.time.DayOfWeek;
import java.time.Month;
import java.util.Set;

/**
 * Ready-made methods for the conditions that Persephone brings with it, so code doesn't have to write their identifiers and values as texts. {@link ClientConditions} has the ones about the window, screens, input and the connection
 * to a server, because these only exist on the client. {@link de.keksuccino.persephone.condition.ConditionRegistry} has the conditions of all mods.
 *
 * <pre>{@code
 * private static final ConditionGroup DANGER = ConditionGroup.allOf(
 *         Conditions.isEntityNearby(EntityTypes.CREEPER, 10),
 *         Conditions.isGameMode(GameType.CREATIVE).negate()
 * );
 *
 * if (DANGER.isMet()) warn();
 * // For a player of a server, in the thread of that server
 * if (DANGER.isMet(ConditionContext.of(player))) warn(player);
 * }</pre>
 *
 * <ul>
 *     <li><b>The methods check nothing</b>, they only create a {@link ConditionInstance}. Instances never change, so create them once and keep them in a constant or field.</li>
 *     <li>Conditions about the player, and about the place where they are, use the player of the {@link de.keksuccino.persephone.condition.ConditionContext}. They are never met without one, for example outside of worlds, so negated
 *     ones always are.</li>
 *     <li>Conditions about the whole world, like {@link #isHardcore()}, use the level of the context, or the one that the player is in. So on dedicated servers, they also need a context with a player or a level.</li>
 *     <li>Most conditions about the player and the world only work in the thread that these belong to: the main thread on the client, and the server thread for players of a server. In all other threads, they are never met, also if they
 *     are negated.</li>
 *     <li>All texts can have placeholders and {@code $$} variables in them. For everything else, {@link ConditionInstance#withValue} can set one, like {@code isEntityNearby("pig", 10).withValue("radius", "$$radius")}.
 *     {@link ConditionInstance#getValues()} has the names of all values that the method set.</li>
 *     <li><b>Never pass texts that other people wrote</b>, like chat messages or names, because placeholders in them would run. On servers, placeholders don't know which player gets checked, so use variables there, see
 *     {@link de.keksuccino.persephone.condition.ConditionContext#getVariables()}.</li>
 *     <li>IDs work with and without {@code minecraft:}. With an ID that doesn't exist, the condition is never met.</li>
 *     <li>Numbers that are {@code NaN} or infinite throw an {@link IllegalArgumentException}.</li>
 * </ul>
 */
public final class Conditions {

    /**
     * The identifiers and legacy identifiers of everything in {@link ClientConditions}. Dedicated servers have to know them, but can't load the class. A test checks that none is missing.
     */
    static final Set<String> CLIENT_ONLY = Set.of("is_fullscreen", "is_window_width", "is_window_height", "is_window_width_bigger_than", "is_window_height_bigger_than", "is_gui_scale", "is_any_screen_open", "is_screen_title", "is_menu_title", "is_debug_overlay_enabled", "is_cursor_holding_inventory_item", "is_item_hovered_in_inventory", "is_active_cursor_type", "is_camera_perspective", "is_resource_pack_enabled", "is_key_pressed", "is_mouse_button_pressed", "mouse_click", "is_singleplayer", "is_multiplayer", "is_server_ip", "is_server_online", "fancymenu_loading_requirement_is_fullscreen", "fancymenu_loading_requirement_is_gui_scale", "fancymenu_loading_requirement_is_multiplayer", "fancymenu_loading_requirement_is_server_online", "fancymenu_loading_requirement_is_singpleplayer", "fancymenu_loading_requirement_is_window_height", "fancymenu_loading_requirement_is_window_height_bigger_than", "fancymenu_loading_requirement_is_window_width", "fancymenu_loading_requirement_is_window_width_bigger_than", "fancymenu_visibility_requirement_is_server_ip");

    private Conditions() {
    }

    /**
     * Gets called by Persephone while the game starts, never call this yourself.
     */
    @ApiStatus.Internal
    public static void registerAll() {
        GeneralConditions.registerAll();
        RealtimeConditions.registerAll();
        PlayerConditions.registerAll();
        WorldConditions.registerAll();
        ConditionRegistry.declareClientOnly(Persephone.MOD_ID, CLIENT_ONLY);
        // Dedicated servers must never load the classes behind these
        if (Services.PLATFORM.isOnClient()) ClientConditions.registerAll();
    }

    // ---------------------------------------- General ----------------------------------------

    /**
     * Is met while the comparison of the two texts is true, for example while {@code text} starts with {@code compareWith}. Upper and lower case matter, and so do spaces. Formatting codes are the same with both prefixes, so {@code &a}
     * equals {@code §a}.
     *
     * @param text Mostly a placeholder, like <code>{"placeholder":"mymod_rank"}</code>.
     */
    @NotNull
    public static ConditionInstance isText(@NotNull String text, @NotNull TextComparison comparison, @NotNull String compareWith) {
        return BuiltInCondition.createInstance("is_text", "mode", ParameterSyntax.write(comparison), "text", text, "compare_with", compareWith);
    }

    /**
     * Is met while the comparison of the two numbers is true, for example while {@code number} is bigger than {@code compareWith}. It's not met if {@code number} is something else than a number.
     *
     * <p>{@link NumberComparison#EQUALS} needs exactly the same number, so calculated ones like {@code 0.1 + 0.2} can be different from what you expect.</p>
     *
     * @param number Mostly a placeholder, like <code>{"placeholder":"mymod_coins"}</code>.
     */
    @NotNull
    public static ConditionInstance isNumber(@NotNull String number, @NotNull NumberComparison comparison, double compareWith) {
        return BuiltInCondition.createInstance("is_number", "mode", ParameterSyntax.write(comparison), "number", number, "compare_with", ParameterSyntax.write(compareWith));
    }

    /**
     * Is met the first time it gets checked, and then never again until the next start of the game or server. Leaving a world doesn't change that, only {@link #resetOncePerSession()} does. On servers, it's met once for all
     * players together, so keep an own instance for every player if each of them should count.
     *
     * <p><b>Create the instance once and keep it.</b> Every call of this method creates one with its own {@linkplain ConditionInstance#getIdentifier() identifier}, and the condition remembers the identifiers that were met already. So a
     * new instance for every check is always met.</p>
     * <pre>{@code
     * private static final ConditionInstance FIRST_TIME = Conditions.oncePerSession();
     *
     * if (FIRST_TIME.isMet()) showWelcomeMessage();
     * }</pre>
     *
     * <p>The identifier stays the same after saving and loading the instance, and also in the results of methods like {@link ConditionInstance#negate()}, so all of these count as the same one. Only
     * {@link ConditionInstance#duplicate()} and files without an {@code id} lead to a new identifier.</p>
     *
     * <p>In a {@link de.keksuccino.persephone.condition.ConditionGroup} where all conditions have to be met, it should be the last one. Otherwise, it's already used up if one of the conditions after it isn't met.</p>
     */
    @NotNull
    public static ConditionInstance oncePerSession() {
        return BuiltInCondition.createInstance("once_per_session");
    }

    /**
     * Makes all {@code once_per_session} conditions count as never checked, so they are met one more time, for example because the user switched to another profile and everything should behave like after starting the game. It counts for the
     * conditions of all mods.
     */
    public static void resetOncePerSession() {
        GeneralConditions.ONCE_PER_SESSION.reset();
    }

    /**
     * Is met if all of these mods are installed. Dedicated servers only know their own mods, not the ones of their players.
     *
     * @param modIds Like {@code sodium}. Without any, it's never met.
     */
    @NotNull
    public static ConditionInstance isModLoaded(@NotNull String... modIds) {
        return BuiltInCondition.createInstance("is_mod_loaded", "mods", ParameterSyntax.writeList(modIds));
    }

    /**
     * Is met while the game is set to this language. For players of a server, it's the language of their own game. Servers themselves have none, so it's never met there without a player.
     *
     * @param language Like {@code en_us}. Upper and lower case don't matter.
     */
    @NotNull
    public static ConditionInstance isLanguage(@NotNull String language) {
        return BuiltInCondition.createInstance("is_language", "language", language);
    }

    /**
     * Is met while this file or directory exists. It has to be in the game directory or in {@code .minecraft}. Everything that placeholders can't read counts as missing, like the accounts of the launcher, see
     * {@link de.keksuccino.persephone.placeholder.placeholders.PlaceholderFiles}.
     *
     * <p>The first check of a path, and the first one after some seconds without a check, look at the drive right away. All others return the last known result and update it in the background, at most once per second. Checks inside
     * of a {@link de.keksuccino.persephone.placeholder.FreshValuesScope} always look at the drive.</p>
     *
     * @param path Like {@code /config/mymod.json} for the game directory, or {@code .minecraft/options.txt} for the default directory of Minecraft. It's never met for an empty path.
     */
    @NotNull
    public static ConditionInstance fileExists(@NotNull String path) {
        return BuiltInCondition.createInstance("file_exists", "path", path);
    }

    /**
     * Is met while the computer has an internet connection. The connection gets tested in the background every 20 seconds, but only as long as something asks for it. Until the first test is done, and for a moment after a break of some
     * minutes, nobody knows the answer. The condition isn't met then, also if it's negated.
     *
     * <p>If you only need to know it once, {@link de.keksuccino.persephone.web.InternetStatus#check()} is better.</p>
     */
    @NotNull
    public static ConditionInstance isInternetConnectionAvailable() {
        return BuiltInCondition.createInstance("is_internet_connection_available");
    }

    /**
     * Is met if the game or dedicated server runs on Windows.
     */
    @NotNull
    public static ConditionInstance isOsWindows() {
        return BuiltInCondition.createInstance("is_os_windows");
    }

    /**
     * Is met if the game or dedicated server runs on macOS.
     */
    @NotNull
    public static ConditionInstance isOsMacos() {
        return BuiltInCondition.createInstance("is_os_macos");
    }

    /**
     * Is met if the game or dedicated server runs on Linux, no matter which distribution. That includes the Steam Deck, and also Android, where the game only runs with special launchers.
     */
    @NotNull
    public static ConditionInstance isOsLinux() {
        return BuiltInCondition.createInstance("is_os_linux");
    }

    // ---------------------------------------- Date and Time ----------------------------------------

    /**
     * Is met while it's one of these years in real life. Always uses the international calendar, even if the computer uses another one.
     *
     * <p>All conditions for the date and time use the time zone of the computer, which is the one of the server on dedicated servers. They also work with another one:</p>
     * <pre>{@code
     * ConditionInstance evening = Conditions.isRealtimeHour(18, 19, 20).withValue("timezone", "Europe/Berlin");
     * }</pre>
     * <p>{@link de.keksuccino.persephone.system.TimeZones} explains which names work. With a name that doesn't exist, the condition is never met.</p>
     *
     * @param years Without any, it's never met.
     */
    @NotNull
    public static ConditionInstance isRealtimeYear(@NotNull int... years) {
        return BuiltInCondition.createInstance("is_realtime_year", "year", ParameterSyntax.writeList(years));
    }

    /**
     * Is met while it's one of these months in real life.
     *
     * @param months Without any, it's never met.
     * @see #isRealtimeYear(int...) How to use another time zone
     */
    @NotNull
    public static ConditionInstance isRealtimeMonth(@NotNull Month... months) {
        return BuiltInCondition.createInstance("is_realtime_month", "month", ParameterSyntax.writeList(months));
    }

    /**
     * Is met while it's one of these days of the month in real life. For a certain date, combine it with {@link #isRealtimeMonth(Month...)}.
     *
     * @param days From 1 to 31. Days that the current month doesn't have are not met, so 31 doesn't work as "last day of the month". Without any, it's never met.
     * @see #isRealtimeYear(int...) How to use another time zone
     */
    @NotNull
    public static ConditionInstance isRealtimeDay(@NotNull int... days) {
        return BuiltInCondition.createInstance("is_realtime_day", "day", ParameterSyntax.writeList(days));
    }

    /**
     * Is met while it's one of these days of the week in real life.
     *
     * @param weekDays Without any, it's never met.
     * @see #isRealtimeYear(int...) How to use another time zone
     */
    @NotNull
    public static ConditionInstance isRealtimeWeekDay(@NotNull DayOfWeek... weekDays) {
        return BuiltInCondition.createInstance("is_realtime_week_day", "week_day", ParameterSyntax.writeList(weekDays));
    }

    /**
     * Is met while it's one of these hours in real life, so 18 is met from 18:00 to 18:59.
     *
     * @param hours From 0 to 23. Without any, it's never met.
     * @see #isRealtimeYear(int...) How to use another time zone
     */
    @NotNull
    public static ConditionInstance isRealtimeHour(@NotNull int... hours) {
        return BuiltInCondition.createInstance("is_realtime_hour", "hour", ParameterSyntax.writeList(hours));
    }

    /**
     * Is met while it's one of these minutes of the hour in real life, so 30 is met for one minute in every hour.
     *
     * @param minutes From 0 to 59. Without any, it's never met.
     * @see #isRealtimeYear(int...) How to use another time zone
     */
    @NotNull
    public static ConditionInstance isRealtimeMinute(@NotNull int... minutes) {
        return BuiltInCondition.createInstance("is_realtime_minute", "minute", ParameterSyntax.writeList(minutes));
    }

    /**
     * Is met while it's one of these seconds of the minute in real life, so 30 is met for one second in every minute. Code that checks it less than once per second can miss that.
     *
     * @param seconds From 0 to 59. Without any, it's never met.
     * @see #isRealtimeYear(int...) How to use another time zone
     */
    @NotNull
    public static ConditionInstance isRealtimeSecond(@NotNull int... seconds) {
        return BuiltInCondition.createInstance("is_realtime_second", "second", ParameterSyntax.writeList(seconds));
    }

    // ---------------------------------------- Player ----------------------------------------

    /**
     * Is met while the player is sprinting, also while they swim, fly or ride a camel. Just walking doesn't count.
     */
    @NotNull
    public static ConditionInstance isPlayerRunning() {
        return BuiltInCondition.createInstance("is_player_running");
    }

    /**
     * Is met while the player is sneaking, also if they only do that because there isn't enough space to stand up. Holding the key while flying like in creative mode, gliding, swimming or riding doesn't
     * count.
     */
    @NotNull
    public static ConditionInstance isPlayerSneaking() {
        return BuiltInCondition.createInstance("is_player_sneaking");
    }

    /**
     * Is met while the player is really swimming, so lying in the water and moving fast. Standing or floating in water and crawling don't count. Fluids of mods count
     * too if they are in the tag {@code minecraft:swimmable}.
     */
    @NotNull
    public static ConditionInstance isPlayerSwimming() {
        return BuiltInCondition.createInstance("is_player_swimming");
    }

    /**
     * Is met while the player is in the air because they jumped or fell, so also if they fall down without a jump or levitate. Flying, gliding, climbing, riding, sleeping, crawling and being in a fluid don't count.
     * Clients don't know if other players are flying, so these count as falling there.
     */
    @NotNull
    public static ConditionInstance isPlayerJumping() {
        return BuiltInCondition.createInstance("is_player_jumping");
    }

    /**
     * Is met while the player is gliding, no matter if an elytra, another item or something else from a mod lets them do that.
     */
    @NotNull
    public static ConditionInstance isPlayerFlyingWithElytra() {
        return BuiltInCondition.createInstance("is_player_flying_with_elytra");
    }

    /**
     * Is met while the player is flying like in creative mode. Other game modes count too if a mod or the server allows flying there, but spectators never do.
     * Clients don't know if other players are flying, so it's never met for them there.
     */
    @NotNull
    public static ConditionInstance isPlayerCreativeFlying() {
        return BuiltInCondition.createInstance("is_player_creative_flying");
    }

    /**
     * Is met while the eyes of the player are in water. Fluids of mods don't count. If it's enough that some part of the player is in the water, use {@link #isPlayerInWater()}.
     */
    @NotNull
    public static ConditionInstance isPlayerUnderWater() {
        return BuiltInCondition.createInstance("is_player_under_water");
    }

    /**
     * Is met while any part of the player is in water, so wet feet are enough. Rain, fluids of mods and sitting in a boat on the water don't count, but flying through water does, also for spectators.
     */
    @NotNull
    public static ConditionInstance isPlayerInWater() {
        return BuiltInCondition.createInstance("is_player_in_water");
    }

    /**
     * Is met while any part of the player is in lava, also if it can't hurt them. Fluids of mods don't count.
     */
    @NotNull
    public static ConditionInstance isPlayerInLava() {
        return BuiltInCondition.createInstance("is_player_in_lava");
    }

    /**
     * Is met while any part of the player is in a fluid, no matter if it's water, lava or a fluid of a mod. Powder snow isn't a fluid.
     */
    @NotNull
    public static ConditionInstance isPlayerInFluid() {
        return BuiltInCondition.createInstance("is_player_in_fluid");
    }

    /**
     * Is met while any part of the player is in powder snow. Walking on top of it with leather boots doesn't count, and spectators don't either. Clients only know this about their own player.
     */
    @NotNull
    public static ConditionInstance isPlayerInPowderSnow() {
        return BuiltInCondition.createInstance("is_player_in_powder_snow");
    }

    /**
     * Is met while the player was in powder snow one tick ago, no matter if they still are. Together with {@link #isPlayerInPowderSnow()}, this tells when they get into it or out of it.
     * Clients only know this about their own player.
     */
    @NotNull
    public static ConditionInstance wasPlayerInPowderSnow() {
        return BuiltInCondition.createInstance("was_player_in_powder_snow");
    }

    /**
     * Is met while the player is as cold as possible, which normally takes 7 seconds in powder snow or with the freezing effect. That's when the cold hurts them and their hearts look frozen. It's over as soon as they start to get warmer,
     * and never happens while they wear something made of leather.
     */
    @NotNull
    public static ConditionInstance isPlayerFullyFrozen() {
        return BuiltInCondition.createInstance("is_player_fully_frozen");
    }

    /**
     * Is met while the player is sitting on or in something, like a horse, a boat or a minecart. It doesn't matter who steers it.
     */
    @NotNull
    public static ConditionInstance isPlayerRidingEntity() {
        return BuiltInCondition.createInstance("is_player_riding_entity");
    }

    /**
     * Is met while the player is riding something that they can jump or dash with, like a horse, a camel or a nautilus with a saddle. They have to be the one who steers it, and a camel that sits doesn't count.
     */
    @NotNull
    public static ConditionInstance isPlayerRidingJumpableEntity() {
        return BuiltInCondition.createInstance("is_player_riding_jumpable_entity");
    }

    /**
     * Is met while the player is riding something that has health, like a horse or a pig, no matter who steers it. That's when Minecraft shows its hearts. Boats and minecarts don't count.
     */
    @NotNull
    public static ConditionInstance isPlayerRidingEntityWithHealth() {
        return BuiltInCondition.createInstance("is_player_riding_entity_with_health");
    }

    // ---------------------------------------- Player Health and Effects ----------------------------------------

    /**
     * Is met while the player has some of the yellow absorption hearts left. The effect alone isn't enough, because it can last longer than its hearts.
     */
    @NotNull
    public static ConditionInstance hasPlayerAbsorptionHearts() {
        return BuiltInCondition.createInstance("has_player_absorption_hearts");
    }

    /**
     * Is met while the player has the wither effect. Clients only know the effects of their own player.
     */
    @NotNull
    public static ConditionInstance isPlayerWithered() {
        return BuiltInCondition.createInstance("is_player_withered");
    }

    /**
     * Is met while the player has the poison effect. Clients only know the effects of their own player.
     */
    @NotNull
    public static ConditionInstance isPlayerPoisoned() {
        return BuiltInCondition.createInstance("is_player_poisoned");
    }

    /**
     * Is met while the player has at least one status effect, also if it's hidden and has no icon. Clients only know the effects of their own player.
     */
    @NotNull
    public static ConditionInstance isAnyEffectActive() {
        return BuiltInCondition.createInstance("is_any_effect_active");
    }

    /**
     * Is met while the player has the status effect, no matter how strong it is or how long it lasts. Clients only know the effects of their own player.
     *
     * @param effect Like {@code minecraft:speed}. Can be a placeholder.
     */
    @NotNull
    public static ConditionInstance isEffectActive(@NotNull String effect) {
        return BuiltInCondition.createInstance("is_effect_active", "effect", effect);
    }

    /**
     * @param effect Like {@code MobEffects.SPEED}.
     * @throws IllegalArgumentException If the effect has no ID, because it isn't registered.
     * @see #isEffectActive(String)
     */
    @NotNull
    public static ConditionInstance isEffectActive(@NotNull Holder<MobEffect> effect) {
        return isEffectActive(effect.getRegisteredNameIfPresent().orElseThrow(() -> new IllegalArgumentException("The effect has no ID, because it isn't registered: " + effect)));
    }

    /**
     * Is met while the next hit of the player wouldn't have its full strength yet. That's the case for a moment after every hit, also if it hits nothing, and after the item in their main hand changes to another one.
     * Mining and using things can cause it too. Clients don't know about the hits of other players.
     */
    @NotNull
    public static ConditionInstance isAttackStrengthWeakened() {
        return BuiltInCondition.createInstance("is_attack_strength_weakened");
    }

    // ---------------------------------------- Player Items ----------------------------------------

    /**
     * Is met while the player is using an item for longer than a click, for example while they eat, drink, draw a bow or block with a shield. Things that are over right away, like placing a block, don't count.
     */
    @NotNull
    public static ConditionInstance isPlayerUsingItem() {
        return BuiltInCondition.createInstance("is_player_using_item");
    }

    /**
     * Is met while the player has a carved pumpkin on their head. Similar items of mods don't count.
     */
    @NotNull
    public static ConditionInstance isPlayerWearingPumpkin() {
        return BuiltInCondition.createInstance("is_player_wearing_pumpkin");
    }

    /**
     * Is met while there is an item in the slot of the player's inventory. Clients only know the armor and the offhand of other players, so it's never met there for all of their other slots.
     *
     * @param slot 0 to 8 is the hotbar, 9 to 35 the rest of the inventory, starting at the top left. 36 to 39 are the boots, leggings, chestplate and helmet, and 40 is the offhand. 41 and 42 are the armor and the saddle of animals, so
     *             players normally have nothing in there. Never met for other numbers.
     */
    @NotNull
    public static ConditionInstance isInventorySlotFilled(int slot) {
        return BuiltInCondition.createInstance("is_inventory_slot_filled", "slot", Integer.toString(slot));
    }

    /**
     * Is met while the hotbar slot is selected, no matter if there is an item in it. Clients don't know which slot other players selected, so it's never met for them there.
     *
     * @param slot 0 is the first slot and 8 the last one. Never met for other numbers.
     */
    @NotNull
    public static ConditionInstance isHotbarSlotSelected(int slot) {
        return BuiltInCondition.createInstance("is_hotbar_slot_selected", "slot", Integer.toString(slot));
    }

    // ---------------------------------------- Player Settings ----------------------------------------

    /**
     * Is met while the left hand is the main hand of the player. Everyone can change that for themselves in the skin customization options.
     */
    @NotNull
    public static ConditionInstance isPlayerLeftHanded() {
        return BuiltInCondition.createInstance("is_player_left_handed");
    }

    /**
     * Is met while the player is in the game mode. For other players, clients only know the one from the tab list. Servers can change that, and it's never met if the player is missing there.
     */
    @NotNull
    public static ConditionInstance isGameMode(@NotNull GameType gameMode) {
        return BuiltInCondition.createInstance("is_game_mode", "game_mode", ParameterSyntax.write(gameMode));
    }

    /**
     * Is met while the player has at least this permission level. Operators of a server normally have level 4, and so do players in their own world if commands are allowed there. Single permissions from mods or plugins don't count.
     * Clients only know the level that the server tells them, and only for their own player. For all others, only level 0 is met there.
     *
     * @param level 0 is everybody, 1 moderators, 2 game masters, 3 admins and 4 owners. Commands like {@code /gamemode} and {@code /give} need level 2. Never met for other numbers.
     */
    @NotNull
    public static ConditionInstance hasPlayerPermissionLevel(int level) {
        return BuiltInCondition.createInstance("has_player_permission_level", "level", Integer.toString(level));
    }

    // ---------------------------------------- World ----------------------------------------

    /**
     * Is met while the player is in a world, no matter if it's a local one or one on a server. That's already the case while the loading screen still waits for the chunks around the player.
     */
    @NotNull
    public static ConditionInstance isWorldLoaded() {
        return BuiltInCondition.createInstance("is_world_loaded");
    }

    /**
     * Is met while the world is in Hardcore mode.
     */
    @NotNull
    public static ConditionInstance isHardcore() {
        return BuiltInCondition.createInstance("is_hardcore");
    }

    /**
     * Is met while the world has this difficulty. Hardcore worlds count as {@link Difficulty#HARD}.
     */
    @NotNull
    public static ConditionInstance isDifficulty(@NotNull Difficulty difficulty) {
        return BuiltInCondition.createInstance("is_difficulty", "difficulty", ParameterSyntax.write(difficulty));
    }

    /**
     * Is met while the block is in the tag. The client gets its tags from the server, so it's never met there outside of worlds.
     *
     * @param block The ID of the block, like {@code minecraft:oak_log}. Mostly a placeholder or a variable makes sense here, like {@code $$block}, see
     *              {@link de.keksuccino.persephone.condition.ConditionContext#getVariables()}.
     * @param tag The ID of the tag, like {@code minecraft:logs}. Can have a {@code #} in front. Items have their own tags, which don't work here.
     */
    @NotNull
    public static ConditionInstance isBlockInTag(@NotNull String block, @NotNull String tag) {
        return BuiltInCondition.createInstance("is_in_tag", "type", "block", "key", block, "tag", tag);
    }

    /**
     * @see #isBlockInTag(String, String)
     */
    @NotNull
    public static ConditionInstance isBlockInTag(@NotNull String block, @NotNull TagKey<Block> tag) {
        return isBlockInTag(block, tag.location().toString());
    }

    /**
     * Is met while the item is in the tag. The client gets its tags from the server, so it's never met there outside of worlds.
     *
     * @param item The ID of the item, like {@code minecraft:diamond_sword}. Mostly a placeholder makes sense here, like {@code slot_item}, which returns the item in an inventory slot. That one only exists on the client, so
     *             use a variable like {@code $$item} on servers.
     * @param tag The ID of the tag, like {@code minecraft:swords}. Can have a {@code #} in front. Blocks have their own tags, which don't work here.
     */
    @NotNull
    public static ConditionInstance isItemInTag(@NotNull String item, @NotNull String tag) {
        return BuiltInCondition.createInstance("is_in_tag", "type", "item", "key", item, "tag", tag);
    }

    /**
     * @see #isItemInTag(String, String)
     */
    @NotNull
    public static ConditionInstance isItemInTag(@NotNull String item, @NotNull TagKey<Item> tag) {
        return isItemInTag(item, tag.location().toString());
    }

    /**
     * Is met while it rains where the player is. Roofs don't matter, so it also counts inside of houses and caves. The biome does, so it's never met in deserts, and in places where it snows instead.
     */
    @NotNull
    public static ConditionInstance isRaining() {
        return BuiltInCondition.createInstance("is_raining");
    }

    /**
     * Is met while it snows where the player is, which only happens in cold biomes and high up in the mountains. Roofs don't matter, so it also counts inside of houses and caves.
     */
    @NotNull
    public static ConditionInstance isSnowing() {
        return BuiltInCondition.createInstance("is_snowing");
    }

    /**
     * Is met while there is a thunderstorm. The biome of the player doesn't matter, so it also counts in deserts. Dimensions without weather, like the Nether and the End, never have one.
     */
    @NotNull
    public static ConditionInstance isThundering() {
        return BuiltInCondition.createInstance("is_thundering");
    }

    /**
     * Is met while there is no rain, snow or thunderstorm. The biome of the player doesn't matter, so the weather isn't clear in a desert while it rains everywhere else. In dimensions without weather, like the Nether and the End,
     * it's always met, but never outside of worlds.
     */
    @NotNull
    public static ConditionInstance isClearWeather() {
        return BuiltInCondition.createInstance("is_clear_weather");
    }

    // ---------------------------------------- Place of the Player ----------------------------------------

    /**
     * Is met while the player is in the biome. Some caves have their own one, so it can be another biome than on the surface above.
     *
     * @param biome Like {@code minecraft:desert}. Tags don't work.
     */
    @NotNull
    public static ConditionInstance isPlayerInBiome(@NotNull String biome) {
        return BuiltInCondition.createInstance("is_player_in_biome", "biome", biome);
    }

    /**
     * @see #isPlayerInBiome(String)
     */
    @NotNull
    public static ConditionInstance isPlayerInBiome(@NotNull ResourceKey<Biome> biome) {
        return isPlayerInBiome(biome.identifier().toString());
    }

    /**
     * Is met while the player is in the dimension.
     *
     * @param dimension Like {@code minecraft:the_nether}.
     */
    @NotNull
    public static ConditionInstance isPlayerInDimension(@NotNull String dimension) {
        return BuiltInCondition.createInstance("is_player_in_dimension", "dimension", dimension);
    }

    /**
     * @see #isPlayerInDimension(String)
     */
    @NotNull
    public static ConditionInstance isPlayerInDimension(@NotNull ResourceKey<Level> dimension) {
        return isPlayerInDimension(dimension.identifier().toString());
    }

    /**
     * Is met while the player is in the structure. Only the server knows the structures, so on the client, this only works for the own player, in singleplayer and on servers that have Persephone. Everywhere else, it's never met
     * there, so the negated condition always is.
     *
     * <p>The client has to ask the server first. Until the answer is there, and again after 10 seconds without a check, the condition isn't met, also if it's negated. After leaving the structure, it still counts for one or two seconds
     * there.</p>
     *
     * @param structure Like {@code minecraft:mansion}. Some kinds have more than one ID, for example every type of village has its own. Tags don't work.
     * @param precision What counts as being in the structure. {@link StructurePrecision#CHUNK} also finds structures that are only close to the player, or far below them.
     */
    @NotNull
    public static ConditionInstance isPlayerInStructure(@NotNull String structure, @NotNull StructurePrecision precision) {
        return BuiltInCondition.createInstance("is_player_in_structure", "structure", structure, "precision", ParameterSyntax.write(precision));
    }

    /**
     * @see #isPlayerInStructure(String, StructurePrecision)
     */
    @NotNull
    public static ConditionInstance isPlayerInStructure(@NotNull ResourceKey<Structure> structure, @NotNull StructurePrecision precision) {
        return isPlayerInStructure(structure.identifier().toString(), precision);
    }

    /**
     * Is met while the player is in the area of a raid, which is when they see its raid bar. The area goes 96 blocks around the center of the raid, also up and down. After a victory or defeat, it still counts for about 30 seconds,
     * until the bar disappears.
     *
     * <p>On the client, this only works for the own player, in singleplayer and on servers that have Persephone. Everywhere else, it's never met there, so the negated condition always is. The client has to
     * ask the server first. Until the answer is there, and again after 10 seconds without a check, the condition isn't met, also if it's negated.</p>
     */
    @NotNull
    public static ConditionInstance isInActiveRaidArea() {
        return BuiltInCondition.createInstance("is_in_active_raid_area");
    }

    /**
     * Is met while at least one entity of this type is around the player, who doesn't count. It can also be another player, or something like an arrow or a dropped item. The client only knows the entities that the server tells it
     * about, so a really big radius doesn't find more of them there.
     *
     * @param entity Like {@code minecraft:creeper}. Tags don't work.
     * @param radius How many blocks the area goes in every direction, starting at the feet of the player, so it's a box and not a ball. It's enough if a part of the entity is in there. Everything above 512 counts as 512, and with a
     *               negative radius, it's never met.
     */
    @NotNull
    public static ConditionInstance isEntityNearby(@NotNull String entity, double radius) {
        return BuiltInCondition.createInstance("is_entity_nearby", "entity", entity, "radius", ParameterSyntax.write(radius));
    }

    /**
     * @throws IllegalArgumentException If the entity has no ID, because it isn't registered.
     * @see #isEntityNearby(String, double)
     */
    @NotNull
    public static ConditionInstance isEntityNearby(@NotNull EntityType<?> entity, double radius) {
        // EntityType.getKey would return the ID of the pig for everything that isn't registered
        ResourceKey<EntityType<?>> key = BuiltInRegistries.ENTITY_TYPE.getResourceKey(entity).orElseThrow(() -> new IllegalArgumentException("The entity has no ID, because it isn't registered: " + entity));
        return isEntityNearby(key.identifier().toString(), radius);
    }

}
