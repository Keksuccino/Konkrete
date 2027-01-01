package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinEntity;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.function.Function;

/**
 * Events about how the player moves. "Running", "swimming" and "in a fluid" mean the same as in the conditions, see {@link de.keksuccino.persephone.condition.conditions.Conditions#isPlayerRunning()},
 * {@link de.keksuccino.persephone.condition.conditions.Conditions#isPlayerSwimming()} and {@link de.keksuccino.persephone.condition.conditions.Conditions#isPlayerInFluid()}.
 *
 * <p>If the player already runs, swims or touches a fluid when they join a world, that counts as the start of it.</p>
 */
public final class MovementEvents {

    private static final Parameter FLUID_TYPE = Parameter.builder("fluid_type", ParameterType.TEXT).example("minecraft:water").build();

    /** The player jumped off the ground. Swimming up, jumping with a horse, and falling down without a jump don't count. */
    public static final EventType<LocalPlayer> JUMPED = builder("player_jumped").legacyIdentifiers("jump").build();

    /** The player started to sprint, also while they swim or fly. */
    public static final EventType<LocalPlayer> STARTED_RUNNING = builder("started_running").source(PlayerState.started(LocalPlayer::isSprinting, Function.identity())).build();

    /** The player doesn't sprint anymore, also because they died. Leaving the world doesn't count. */
    public static final EventType<LocalPlayer> STOPPED_RUNNING = builder("stopped_running").source(PlayerState.stopped(LocalPlayer::isSprinting, Function.identity())).build();

    /** The player started to really swim, so they lie in the fluid and move fast. Just standing or floating in it doesn't count. The data is the fluid, which is mostly water, but it can also be one from a mod. */
    public static final EventType<Fluid> STARTED_SWIMMING = fluidBuilder("started_swimming").source(fluidEntered(MovementEvents::getSwimmingFluid)).legacyIdentifiers("start_swimming").build();

    /** The player doesn't swim anymore, but they can still be in the fluid. The data is the fluid they were swimming in. Leaving the world doesn't count. */
    public static final EventType<Fluid> STOPPED_SWIMMING = fluidBuilder("stopped_swimming").source(fluidLeft(MovementEvents::getSwimmingFluid)).legacyIdentifiers("stop_swimming").build();

    /**
     * The player got into a fluid, wet feet are enough. The data is that fluid. Getting from one fluid right into another one doesn't count, because they were in a fluid all the time.
     */
    public static final EventType<Fluid> STARTED_TOUCHING_FLUID = fluidBuilder("started_touching_fluid").source(fluidEntered(MovementEvents::getTouchedFluid)).legacyIdentifiers("start_touching_fluid").build();

    /** The player isn't in any fluid anymore. The data is the last one they were in. Leaving the world doesn't count. */
    public static final EventType<Fluid> STOPPED_TOUCHING_FLUID = fluidBuilder("stopped_touching_fluid").source(fluidLeft(MovementEvents::getTouchedFluid)).legacyIdentifiers("stop_touching_fluid").build();

    /**
     * The player got from one block to another one. That's also the case for teleports, for respawning, and while flying and riding. Joining a world and changing the dimension don't count, but everything after that does.
     *
     * <p>If the player is really fast, there can be blocks between both positions.</p>
     */
    public static final EventType<PositionChange> BLOCK_POSITION_CHANGED = ClientEvents.<PositionChange>builder("position_changed", Category.PLAYER, Availability.WORLD)
            .variable(positionVariable("old_pos_x", "120"), change -> ParameterSyntax.write(change.previous().getX()))
            .variable(positionVariable("old_pos_y", "64"), change -> ParameterSyntax.write(change.previous().getY()))
            .variable(positionVariable("old_pos_z", "-35"), change -> ParameterSyntax.write(change.previous().getZ()))
            .variable(positionVariable("new_pos_x", "121"), change -> ParameterSyntax.write(change.current().getX()))
            .variable(positionVariable("new_pos_y", "64"), change -> ParameterSyntax.write(change.current().getY()))
            .variable(positionVariable("new_pos_z", "-35"), change -> ParameterSyntax.write(change.current().getZ()))
            .source(PlayerState.changed(MovementEvents::getPlace, (player, previous, current) -> getPositionChange(previous, current)))
            .build();

    private MovementEvents() {
    }

    static void registerAll() {
        ClientEvents.register(JUMPED, STARTED_RUNNING, STOPPED_RUNNING, STARTED_SWIMMING, STOPPED_SWIMMING, STARTED_TOUCHING_FLUID, STOPPED_TOUCHING_FLUID, BLOCK_POSITION_CHANGED);
    }

    @NotNull
    private static EventType.Builder<LocalPlayer> builder(@NotNull String id) {
        return ClientEvents.builder(id, Category.PLAYER, Availability.WORLD);
    }

    // ---------------------------------------- Fluids ----------------------------------------

    @NotNull
    private static EventType.Builder<Fluid> fluidBuilder(@NotNull String id) {
        return ClientEvents.<Fluid>builder(id, Category.PLAYER, Availability.WORLD).variable(FLUID_TYPE, fluid -> BuiltInRegistries.FLUID.getKey(fluid).toString());
    }

    /**
     * @param fluid Returns {@link Fluids#EMPTY} if there is none.
     */
    @NotNull
    static EventType.Source<Fluid> fluidEntered(@NotNull Function<LocalPlayer, Fluid> fluid) {
        return PlayerState.changed(fluid, (player, previous, current) -> (isFluid(current) && !isFluid(previous)) ? current : null);
    }

    /**
     * @see #fluidEntered(Function)
     */
    @NotNull
    static EventType.Source<Fluid> fluidLeft(@NotNull Function<LocalPlayer, Fluid> fluid) {
        return PlayerState.changed(fluid, (player, previous, current) -> (isFluid(previous) && !isFluid(current)) ? previous : null);
    }

    private static boolean isFluid(@Nullable Fluid fluid) {
        return (fluid != null) && (fluid != Fluids.EMPTY);
    }

    @NotNull
    private static Fluid getSwimmingFluid(@NotNull LocalPlayer player) {
        if (!player.isSwimming()) return Fluids.EMPTY;
        List<Holder<Fluid>> fluids = getFluids(player);
        for (Holder<Fluid> fluid : fluids) {
            if (fluid.is(FluidTags.SWIMMABLE)) return fluid.value();
        }
        return getFirst(fluids);
    }

    @NotNull
    private static Fluid getTouchedFluid(@NotNull LocalPlayer player) {
        return player.isInLiquid() ? getFirst(getFluids(player)) : Fluids.EMPTY;
    }

    /**
     * @return All fluids that the player is in right now, with the same rules as {@link LocalPlayer#isInLiquid()}.
     */
    @NotNull
    private static List<Holder<Fluid>> getFluids(@NotNull LocalPlayer player) {
        // 0 is how deep the player has to be in the fluid. Minecraft uses the same for jumping while they don't stand on the ground.
        return ((AccessorMixinEntity) player).get_fluidInteraction_Persephone().getFluidsToJumpIn(0.0D);
    }

    @NotNull
    private static Fluid getFirst(@NotNull List<Holder<Fluid>> fluids) {
        // The list can only be empty if a mod has other rules for swimming or for being in a fluid
        return fluids.isEmpty() ? Fluids.WATER : fluids.getFirst().value();
    }

    // ---------------------------------------- Position ----------------------------------------

    @NotNull
    private static Parameter positionVariable(@NotNull String name, @NotNull String example) {
        return Parameter.builder(name, ParameterType.INTEGER).example(example).build();
    }

    /**
     * @return NULL while the world loads, because the server only sends the real position during that.
     */
    @Nullable
    private static Place getPlace(@NotNull LocalPlayer player) {
        return player.connection.hasClientLoaded() ? new Place(player.level().dimension(), player.blockPosition()) : null;
    }

    /**
     * @return NULL if both positions can't get compared, because there is no old one, or because it's in another dimension.
     */
    @Nullable
    static PositionChange getPositionChange(@Nullable Place previous, @NotNull Place current) {
        return ((previous != null) && previous.dimension().equals(current.dimension())) ? new PositionChange(previous.pos(), current.pos()) : null;
    }

    record Place(@NotNull ResourceKey<Level> dimension, @NotNull BlockPos pos) {
    }

    /**
     * @param previous The block position of the feet before.
     * @param current The block position of the feet now.
     */
    public record PositionChange(@NotNull BlockPos previous, @NotNull BlockPos current) {
    }

}
