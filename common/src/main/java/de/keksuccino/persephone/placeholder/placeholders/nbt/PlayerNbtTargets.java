package de.keksuccino.persephone.placeholder.placeholders.nbt;

import com.google.common.collect.MapMaker;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.advancements.predicates.NbtPredicate;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.selector.EntitySelectorParser;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Finds the targets of queries from the view of a player, like commands do it. Only works in the main thread of the server.
 */
final class PlayerNbtTargets implements ServerNbtReader.TargetSource {

    private static final String SELF_SELECTOR = "@s";

    /**
     * Converting an entity with many items to NBT is slow, and players often show many values of the same one. The data can't change much within a tick, so it only gets converted once per tick.
     * Weak keys also compare by identity, which is important because different entities count as equal if they have the same ID.
     */
    private static final Map<Object, CompoundTag> DATA_OF_THIS_TICK = new MapMaker().weakKeys().makeMap();
    private static int dataTick;

    private final ServerPlayer player;
    private final ServerLevel level;
    private final MinecraftServer server;
    private final boolean allowSelectors;

    /**
     * @param allowSelectors Without that, only the names and UUIDs of entities work, because selectors can search through all entities.
     */
    PlayerNbtTargets(@NotNull ServerPlayer player, boolean allowSelectors) {
        this.player = player;
        this.level = player.level();
        this.server = this.level.getServer();
        this.allowSelectors = allowSelectors;
    }

    @Override
    public boolean isSelf(@NotNull String selector) {
        return isSelf(selector, this.player.getGameProfile().name(), this.player.getUUID());
    }

    static boolean isSelf(@NotNull String selector, @NotNull String name, @NotNull UUID uuid) {
        // Commands also ignore the case of names
        return selector.equals(SELF_SELECTOR) || selector.equalsIgnoreCase(name) || selector.equalsIgnoreCase(uuid.toString());
    }

    @Override
    @NotNull
    public NbtTarget getSelf() {
        return new NbtTarget.OfEntity(this.player);
    }

    @Override
    @Nullable
    public NbtTarget find(@NotNull NbtQuery query) throws CommandSyntaxException {
        return switch ((query.source() != null) ? query.source().toLowerCase(Locale.ROOT) : "") {
            case "entity" -> this.findEntity(query.entitySelector());
            case "block" -> this.findBlock(query.blockPosition());
            case "storage" -> findStorage(query.storageId());
            default -> null;
        };
    }

    @Nullable
    private NbtTarget findEntity(@Nullable String selector) throws CommandSyntaxException {
        if ((selector == null) || selector.isEmpty()) return null;
        return new NbtTarget.OfEntity(new EntitySelectorParser(new StringReader(selector), this.allowSelectors).parse().findSingleEntity(this.player.createCommandSourceStack()));
    }

    @Nullable
    private NbtTarget findBlock(@Nullable String position) throws CommandSyntaxException {
        if ((position == null) || position.isEmpty()) return null;
        BlockPos pos = BlockPosArgument.blockPos().parse(new StringReader(position)).getBlockPos(this.player.createCommandSourceStack());
        // Must never load chunks, because that is slow and changes the world
        BlockEntity block = (this.level.isInWorldBounds(pos) && this.level.hasChunkAt(pos)) ? this.level.getBlockEntity(pos) : null;
        return (block != null) ? new NbtTarget.OfBlock(block) : null;
    }

    @Nullable
    private static NbtTarget findStorage(@Nullable String id) {
        Identifier parsed = (id != null) ? Identifier.tryParse(id) : null;
        return (parsed != null) ? new NbtTarget.OfStorage(parsed) : null;
    }

    @Override
    @NotNull
    public CompoundTag read(@NotNull NbtTarget target) {
        return switch (target) {
            case NbtTarget.OfEntity(Entity entity) -> this.getDataOfThisTick(entity, () -> NbtPredicate.getEntityTagToCompare(entity));
            case NbtTarget.OfBlock(BlockEntity block) -> this.getDataOfThisTick(block, () -> block.saveWithFullMetadata(this.server.registryAccess()));
            case NbtTarget.OfStorage(Identifier id) -> this.server.getCommandStorage().get(id);
        };
    }

    @NotNull
    private CompoundTag getDataOfThisTick(@NotNull Object target, @NotNull Supplier<CompoundTag> reader) {
        if (this.server.getTickCount() != dataTick) {
            DATA_OF_THIS_TICK.clear();
            dataTick = this.server.getTickCount();
        }
        return DATA_OF_THIS_TICK.computeIfAbsent(target, ignored -> reader.get());
    }

}
