package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.level.LevelHook;
import de.keksuccino.persephone.level.LevelTopicClient;
import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinEntity;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.player.PlayerDeath;
import de.keksuccino.persephone.player.PlayerDeaths;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.PositionAndRotation;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * Events about the life of the player, like their health and effects.
 *
 * <p>If the player already burns, freezes or drowns when they join a world, that counts as the start of it.</p>
 */
public final class PlayerEvents {

    /** The position of the flag in the byte with the flags that the server sends for every entity. */
    private static final int ON_FIRE_FLAG = 0;
    /** How much the player has to thaw until they can get fully frozen again. */
    private static final int THAWED_TICKS = 20;

    // Has to be above the events that use it
    private static final SharedSource EFFECTS = new SharedSource(PlayerEvents::startEffectTracker);

    /**
     * The player died. Happens right after the death screen opened, so listeners can open another screen instead. In worlds without a death screen, it happens after the player asked for the respawn.
     *
     * @see PlayerDeaths#getLast()
     */
    public static final EventType<Death> DIED = ClientEvents.<Death>builder("player_died", Category.PLAYER, Availability.WORLD)
            .variable(Parameter.builder("days_survived", ParameterType.INTEGER).example("12").build(), death -> ParameterSyntax.write(death.daysSurvived()))
            .variable(Parameter.builder("death_reason_string", ParameterType.TEXT).example("Steve fell from a high place").optional().build(), death -> death.details().plainText())
            .variable(Parameter.builder("death_reason_component", ParameterType.TEXT).example("{\"translate\":\"death.attack.fall\",\"with\":[\"Steve\"]}").optional().build(), PlayerEvents::writeDeathMessage)
            .variable(SharedVariables.DEATH_POS_X, death -> ParameterSyntax.write(death.details().position().x()))
            .variable(SharedVariables.DEATH_POS_Y, death -> ParameterSyntax.write(death.details().position().y()))
            .variable(SharedVariables.DEATH_POS_Z, death -> ParameterSyntax.write(death.details().position().z()))
            .variable(SharedVariables.DIMENSION_KEY, death -> death.details().dimension().identifier().toString())
            .source(PlayerEvents::listenToDeaths)
            .legacyIdentifiers("player_death")
            .build();

    /**
     * Another player died. The server only tells that about players who are close enough to be visible.
     */
    public static final EventType<OtherDeath> OTHER_PLAYER_DIED = ClientEvents.<OtherDeath>builder("other_player_died", Category.PLAYER, Availability.WORLD)
            .variable(SharedVariables.PLAYER_NAME, OtherDeath::name)
            .variable(SharedVariables.PLAYER_UUID, death -> death.uuid().toString())
            .variable(SharedVariables.DEATH_POS_X, death -> ParameterSyntax.write(death.position().x()))
            .variable(SharedVariables.DEATH_POS_Y, death -> ParameterSyntax.write(death.position().y()))
            .variable(SharedVariables.DEATH_POS_Z, death -> ParameterSyntax.write(death.position().z()))
            .build();

    /**
     * Something took health or absorption hearts from the player. Hits that don't hurt are no event, for example if a shield blocks them.
     *
     * <p>Mostly happens in the same tick in which the server sends the new health. It can take some ticks longer if the player has absorption hearts, or if the server didn't tell what it was. The hit that kills the player always comes right
     * before {@link #DIED}.</p>
     */
    public static final EventType<Damage> DAMAGE_TAKEN = ClientEvents.<Damage>builder("damage_taken", Category.PLAYER, Availability.WORLD)
            .variable(Parameter.builder("damage_amount", ParameterType.DECIMAL).example("2.5").build(), damage -> writeRounded(damage.amount()))
            .variable(Parameter.builder("damage_type", ParameterType.TEXT).example("minecraft:fall").optional().build(), damage -> (damage.source() != null) ? writeKey(damage.source().typeHolder()) : "")
            .variable("is_fatal_damage", ParameterType.BOOLEAN, damage -> Boolean.toString(damage.fatal()))
            .variable(Parameter.builder("damage_source", ParameterType.TEXT).example("minecraft:zombie").optional().build(), PlayerEvents::writeAttacker)
            .source(PlayerEvents::trackDamage)
            .build();

    /**
     * The player got or lost experience, or spent levels. If they lose it by dying, this happens after the respawn. What they already have when they join a world is no change.
     */
    public static final EventType<ExperienceChange> EXPERIENCE_CHANGED = ClientEvents.<ExperienceChange>builder("experience_changed", Category.PLAYER, Availability.WORLD)
            .variable(Parameter.builder("new_experience_amount", ParameterType.INTEGER).example("315").build(), change -> ParameterSyntax.write(change.current().total()))
            .variable(Parameter.builder("old_experience_amount", ParameterType.INTEGER).example("300").build(), change -> ParameterSyntax.write(change.previous().total()))
            .variable(Parameter.builder("new_experience_level", ParameterType.INTEGER).example("15").build(), change -> ParameterSyntax.write(change.current().level()))
            .variable(Parameter.builder("old_experience_level", ParameterType.INTEGER).example("14").build(), change -> ParameterSyntax.write(change.previous().level()))
            .variable("is_level_up", ParameterType.BOOLEAN, change -> Boolean.toString(change.isLevelUp()))
            .source(PlayerState.changed(Experience::of, (player, previous, current) -> (previous != null) ? new ExperienceChange(previous, current) : null))
            .build();

    /**
     * The player got a status effect that they didn't have before. An effect that only gets longer or stronger doesn't count, and neither do the ones that they already have when they join a world.
     *
     * <p>The data is a copy from that moment, so its duration doesn't count down.</p>
     */
    public static final EventType<MobEffectInstance> EFFECT_GAINED = effectBuilder("effect_gained")
            .variable(Parameter.builder("effect_duration", ParameterType.INTEGER).example("600").optional().build(), effect -> effect.isInfiniteDuration() ? "" : ParameterSyntax.write(effect.getDuration()))
            .build();

    /**
     * A status effect of the player ended or got removed. If they lose it by dying, this happens after the respawn. Leaving the world doesn't count.
     *
     * <p>The data is a copy of what the effect was like at the end.</p>
     */
    public static final EventType<MobEffectInstance> EFFECT_LOST = effectBuilder("effect_lost").build();

    /**
     * The player started to burn. Only what the server says counts, so running through a fire without catching fire doesn't, and neither does standing in one in creative mode.
     */
    public static final EventType<LocalPlayer> STARTED_BURNING = builder("started_burning").source(PlayerState.started(PlayerEvents::isBurning, Function.identity())).build();

    /** The player doesn't burn anymore, also because they died. Leaving the world doesn't count. */
    public static final EventType<LocalPlayer> STOPPED_BURNING = builder("stopped_burning").source(PlayerState.stopped(PlayerEvents::isBurning, Function.identity())).build();

    /** The player started to get cold, mostly because they are in powder snow. {@link #FULLY_FROZEN} happens when it starts to hurt. */
    public static final EventType<Freezing> STARTED_FREEZING = ClientEvents.<Freezing>builder("started_freezing", Category.PLAYER, Availability.WORLD)
            .variable(Parameter.builder("freezing_intensity", ParameterType.DECIMAL).range(0.0D, 1.0D).example("0.007").build(), freezing -> writeRounded(freezing.intensity()))
            .source(PlayerState.started(LocalPlayer::isFreezing, player -> new Freezing(player, player.getPercentFrozen())))
            .build();

    /** The player is completely warm again, which takes a moment after leaving the powder snow. Also happens if they die. Leaving the world doesn't count. */
    public static final EventType<LocalPlayer> STOPPED_FREEZING = builder("stopped_freezing").source(PlayerState.stopped(LocalPlayer::isFreezing, Function.identity())).build();

    /** The player is so cold that it hurts from now on. Means the same as the condition {@link de.keksuccino.persephone.condition.conditions.Conditions#isPlayerFullyFrozen()}. */
    public static final EventType<LocalPlayer> FULLY_FROZEN = builder("fully_frozen").source(startedLasting((player, wasFrozen) -> isFullyFrozen(player.getTicksFrozen(), player.getTicksRequiredToFreeze(), wasFrozen))).build();

    /** The player has no air left and took the first damage because of that. Only happens again after they got some air. */
    public static final EventType<LocalPlayer> STARTED_DROWNING = builder("started_drowning").source(startedLasting((player, wasDrowning) -> isDrowning(player.getAirSupply(), player.getLastDamageSource(), wasDrowning))).build();

    /**
     * The player unlocked an advancement. Also happens if the game shows no toast for it. Technical advancements that players never see don't count, like the ones that unlock recipes, so the data always has a
     * {@linkplain net.minecraft.advancements.Advancement#display() display}.
     */
    public static final EventType<AdvancementHolder> ADVANCEMENT_UNLOCKED = ClientEvents.<AdvancementHolder>builder("advancement_unlocked", Category.PLAYER, Availability.WORLD)
            .variable(Parameter.builder("advancement_key", ParameterType.TEXT).legacyNames("achievement_key").example("minecraft:story/mine_diamond").build(), advancement -> advancement.id().toString())
            .variable(Parameter.builder("advancement_title", ParameterType.TEXT).legacyNames("achievement_title").example("Diamonds!").build(), advancement -> getDisplay(advancement).title().getString())
            .variable(Parameter.builder("advancement_description", ParameterType.TEXT).legacyNames("achievement_description").example("Acquire diamonds").build(), advancement -> getDisplay(advancement).description().getString())
            .variable(Parameter.builder("advancement_icon_item_key", ParameterType.TEXT).legacyNames("achievement_icon_item_key").example("minecraft:diamond").build(), advancement -> writeKey(getDisplay(advancement).icon().item()))
            .variable(Parameter.builder("advancement_type", ParameterType.CHOICE).legacyNames("achievement_type").options(Arrays.stream(AdvancementType.values()).map(AdvancementType::getSerializedName).toArray(String[]::new)).build(), advancement -> getDisplay(advancement).type().getSerializedName())
            .legacyIdentifiers("achievement_unlocked")
            .build();

    private PlayerEvents() {
    }

    static void registerAll() {
        ClientEvents.register(DIED, OTHER_PLAYER_DIED, DAMAGE_TAKEN, EXPERIENCE_CHANGED, EFFECT_GAINED, EFFECT_LOST);
        ClientEvents.register(STARTED_BURNING, STOPPED_BURNING, STARTED_FREEZING, STOPPED_FREEZING, FULLY_FROZEN, STARTED_DROWNING);
        ClientEvents.register(ADVANCEMENT_UNLOCKED);
    }

    @NotNull
    private static EventType.Builder<LocalPlayer> builder(@NotNull String id) {
        return ClientEvents.builder(id, Category.PLAYER, Availability.WORLD);
    }

    // ---------------------------------------- Variables ----------------------------------------

    @NotNull
    private static String writeKey(@NotNull Holder<?> holder) {
        return holder.unwrapKey().map(key -> key.identifier().toString()).orElse("");
    }

    /**
     * Floats are not exact, so without this, 2.7 would become 2.7000008.
     */
    @NotNull
    private static String writeRounded(float number) {
        return ParameterSyntax.write(MathUtils.round(number, 3));
    }

    /**
     * @return Empty if the world shows no death messages.
     */
    @NotNull
    private static String writeDeathMessage(@NotNull Death death) {
        return death.details().plainText().isEmpty() ? "" : death.details().json();
    }

    /**
     * @return Who attacked the player. For things without an owner, it's the thing itself, like an arrow of a dispenser.
     */
    @NotNull
    private static String writeAttacker(@NotNull Damage damage) {
        if (damage.source() == null) return "";
        Entity attacker = (damage.source().getEntity() != null) ? damage.source().getEntity() : damage.source().getDirectEntity();
        return (attacker != null) ? SharedVariables.writeKey(attacker.getType()) : "";
    }

    @NotNull
    private static DisplayInfo getDisplay(@NotNull AdvancementHolder advancement) {
        return advancement.value().display().orElseThrow();
    }

    // ---------------------------------------- Death and Damage ----------------------------------------

    @NotNull
    private static Runnable listenToDeaths(@NotNull EventType<Death> event) {
        SurvivalTime survivalTime = new SurvivalTime(PlayerEvents::requestStatistics);
        ClientHook.Listener ticks = ClientHooks.TICK_END.register(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.isPaused()) return;
            LocalPlayer player = minecraft.player;
            int statistic = (player != null) ? player.getStats().getValue(Stats.CUSTOM, Stats.TIME_SINCE_DEATH) : 0;
            survivalTime.tick(LevelTopicClient.getSession(), statistic, (player != null) && player.isAlive());
        });
        LevelHook.Listener<PlayerDeath> deaths = PlayerDeaths.DIED.register(death -> event.fire(new Death(death, survivalTime.finish())));
        return () -> {
            ticks.remove();
            deaths.remove();
        };
    }

    private static void requestStatistics() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) player.connection.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_STATS));
    }

    @NotNull
    private static Runnable trackDamage(@NotNull EventType<Damage> event) {
        DamageTracker tracker = new DamageTracker(event::fire);
        ClientHook.Listener ticks = ClientHooks.TICK_END.register(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (!minecraft.isPaused()) tracker.onTick(DamageTracker.Vitals.of(minecraft.player));
        });
        LevelHook.Listener<LocalPlayer> hits = PlayerPackets.HIT.register(player -> {
            DamageSource source = player.getLastDamageSource();
            if (source != null) tracker.onHit(DamageTracker.Vitals.of(player), source);
        });
        LevelHook.Listener<LocalPlayer> kills = PlayerPackets.KILLED.register(player -> tracker.onKilled(DamageTracker.Vitals.of(player)));
        return () -> {
            ticks.remove();
            hits.remove();
            kills.remove();
        };
    }

    // ---------------------------------------- Effects ----------------------------------------

    @NotNull
    private static EventType.Builder<MobEffectInstance> effectBuilder(@NotNull String id) {
        return ClientEvents.<MobEffectInstance>builder(id, Category.PLAYER, Availability.WORLD)
                .variable(Parameter.builder("effect_key", ParameterType.TEXT).example("minecraft:speed").build(), effect -> writeKey(effect.getEffect()))
                .variable(Parameter.builder("effect_type", ParameterType.CHOICE).options("positive", "negative", "neutral").build(), PlayerEvents::writeEffectType)
                .variable(Parameter.builder("effect_level", ParameterType.INTEGER).example("1").build(), effect -> ParameterSyntax.write(effect.getAmplifier() + 1L))
                .source(EFFECTS.forEvent());
    }

    @NotNull
    private static String writeEffectType(@NotNull MobEffectInstance effect) {
        return switch (effect.getEffect().value().getCategory()) {
            case BENEFICIAL -> "positive";
            case HARMFUL -> "negative";
            case NEUTRAL -> "neutral";
        };
    }

    @NotNull
    private static Runnable startEffectTracker() {
        EffectTracker tracker = new EffectTracker(EFFECT_GAINED::fire, EFFECT_LOST::fire);
        // Right after the packets, so short effects can't get missed, and the duration is exactly the one that the server sent
        LevelHook.Listener<LocalPlayer> updates = PlayerPackets.EFFECTS_UPDATED.register(player -> updateEffects(tracker, player));
        // There is no packet that tells when all effects are there after joining and respawning
        ClientHook.Listener ticks = ClientHooks.TICK_END.register(() -> updateEffects(tracker, Minecraft.getInstance().player));
        return () -> {
            updates.remove();
            ticks.remove();
        };
    }

    private static void updateEffects(@NotNull EffectTracker tracker, @Nullable LocalPlayer player) {
        tracker.update(LevelTopicClient.getSession(), ((player != null) && PlayerPackets.knowsHealth(player)) ? player.getActiveEffectsMap() : null);
    }

    // ---------------------------------------- Fire, Cold and Water ----------------------------------------

    /**
     * {@link Entity#isOnFire()} is also TRUE for every contact with fire and lava, because the client doesn't know if the player really catches fire.
     */
    private static boolean isBurning(@NotNull LocalPlayer player) {
        return ((AccessorMixinEntity) player).invoke_getSharedFlag_Persephone(ON_FIRE_FLAG);
    }

    /**
     * The client counts on its own until the next packet arrives, so the value can go back a bit. That must not count as getting frozen again.
     */
    static boolean isFullyFrozen(int ticksFrozen, int requiredTicks, boolean wasFullyFrozen) {
        return ticksFrozen >= (wasFullyFrozen ? (requiredTicks - THAWED_TICKS) : requiredTicks);
    }

    /**
     * Other damage in between changes nothing, so only getting some air ends it.
     *
     * @param lastDamage What hurt the player in the last two seconds. Drowning does that every second.
     */
    static boolean isDrowning(int airSupply, @Nullable DamageSource lastDamage, boolean wasDrowning) {
        return (airSupply <= 0) && (wasDrowning || ((lastDamage != null) && lastDamage.is(DamageTypeTags.IS_DROWNING)));
    }

    /**
     * Like {@link PlayerState#started}, but the state can depend on if it already was the case after the last tick.
     */
    @NotNull
    private static EventType.Source<LocalPlayer> startedLasting(@NotNull BiPredicate<LocalPlayer, Boolean> state) {
        return PlayerState.<LocalPlayer, Boolean>changedFrom((player, wasActive) -> state.test(player, Boolean.TRUE.equals(wasActive)), (player, previous, current) -> current ? player : null);
    }

    // ---------------------------------------- Data ----------------------------------------

    /**
     * @param details How and where the player died.
     * @param ticksSurvived For how long the player survived since their last death on this server, or since they joined if the server doesn't tell it.
     */
    public record Death(@NotNull PlayerDeath details, long ticksSurvived) {

        /**
         * @return Complete days of the game, which take 20 minutes each.
         */
        public long daysSurvived() {
            return this.ticksSurvived / SharedConstants.TICKS_PER_GAME_DAY;
        }

    }

    /**
     * @param player Can change after this, unlike everything else.
     * @param name The name of their account.
     */
    public record OtherDeath(@NotNull Player player, @NotNull String name, @NotNull UUID uuid, @NotNull Vec3 position) {

        @NotNull
        static OtherDeath of(@NotNull Player player) {
            // The game moves other players smoothly, so they are always a bit behind of where they really are
            PositionAndRotation target = player.getInterpolation().target();
            return new OtherDeath(player, player.getGameProfile().name(), player.getUUID(), (target != null) ? target.position() : player.position());
        }

    }

    /**
     * @param amount How much the player really lost, so without everything that their armor and effects blocked. Every heart is 2, and absorption hearts count too.
     * @param source What it was. NULL if the server didn't tell it, for example because the hit came right after another one.
     * @param fatal If it killed the player.
     */
    public record Damage(float amount, @Nullable DamageSource source, boolean fatal) {
    }

    /**
     * @param total All experience points, see {@link Player#totalExperience}. Stays the same when the player spends levels.
     * @param progress How full the bar is, from 0 to 1.
     */
    public record Experience(int total, int level, float progress) {

        /**
         * @return NULL if the server didn't send it yet.
         */
        @Nullable
        static Experience of(@NotNull LocalPlayer player) {
            return PlayerPackets.knowsExperience(player) ? new Experience(player.totalExperience, player.experienceLevel, player.experienceProgress) : null;
        }

    }

    public record ExperienceChange(@NotNull Experience previous, @NotNull Experience current) {

        public boolean isLevelUp() {
            return this.current.level() > this.previous.level();
        }

    }

    /**
     * @param intensity How cold the player is, from 0 to 1, where 1 is {@linkplain #FULLY_FROZEN fully frozen}.
     */
    public record Freezing(@NotNull LocalPlayer player, float intensity) {
    }

}
