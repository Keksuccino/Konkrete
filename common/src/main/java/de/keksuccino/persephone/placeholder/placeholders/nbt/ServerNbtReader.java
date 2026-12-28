package de.keksuccino.persephone.placeholder.placeholders.nbt;

import com.google.common.collect.MapMaker;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.keksuccino.persephone.nbt.NbtNumbers;
import de.keksuccino.persephone.placeholder.PlaceholderParser;
import de.keksuccino.persephone.placeholder.placeholders.remote.ServerValue;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.commands.arguments.NbtPathArgument;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.Util;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongSupplier;

/**
 * Reads NBT data on the server for the placeholders of players.
 *
 * <ul>
 *     <li>Players with the permission for {@code /data get} can read everything that command can read. NBT data tells everything about other players, chests, command blocks and data packs, and
 *     Minecraft itself also never sends it to anyone else.</li>
 *     <li>All others can only read a part of their own data, see {@link OwnPlayerData}.</li>
 *     <li>The server only spends a small amount of time per player for this, see {@link WorkBudget}.</li>
 * </ul>
 *
 * <p>Other mods can allow more:</p>
 * <pre>{@code
 * // Everyone can see the points that a data pack stores
 * ServerNbtReader.addAccessRule((player, target) -> (target instanceof NbtTarget.OfStorage(Identifier id)) && id.equals(POINTS_STORAGE));
 * }</pre>
 */
public final class ServerNbtReader {

    /** Nobody writes selectors or paths that are that long. */
    static final int MAX_QUERY_TEXT_LENGTH = 4096;
    /**
     * Minecraft parses NBT in selectors and paths recursively, without any limit. A few hundred nested brackets are enough for a {@link StackOverflowError}, which crashes the server if
     * nothing catches it.
     */
    static final int MAX_QUERY_BRACKETS = 128;
    /** Longer texts are useless for placeholders, because the parser doesn't accept them. */
    static final int MAX_ANSWER_LENGTH = PlaceholderParser.MAX_TEXT_LENGTH;
    /** Texts are never much shorter than their data, so this avoids converting data that would be too long anyway. */
    private static final int MAX_DATA_BYTES = 1024 * 1024;

    private static final Logger LOGGER = LogManager.getLogger();
    private static final long LOG_COOLDOWN_MILLIS = 10_000L;

    private static final List<NbtAccessRule> ACCESS_RULES = new CopyOnWriteArrayList<>();
    /** By connection, because players get replaced when they respawn. */
    private static final Map<Object, WorkBudget> BUDGETS = new MapMaker().weakKeys().makeMap();
    private static long nextFailureLogMillis = Long.MIN_VALUE;

    private ServerNbtReader() {
    }

    /**
     * Best to call while the game starts. Players without permission still can't use selectors with it, only the names and UUIDs of entities.
     */
    public static void addAccessRule(@NotNull NbtAccessRule rule) {
        ACCESS_RULES.add(Objects.requireNonNull(rule));
    }

    /**
     * Only works in the main thread of the server.
     *
     * @return An empty value if there is no such data, if the query is invalid, or if the player isn't allowed to read it. NULL if the player asked for too much, and has to try it again later.
     */
    @Nullable
    public static ServerValue read(@NotNull ServerPlayer player, @NotNull NbtQuery query) {
        boolean permitted = player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
        AccessCheck rules = ACCESS_RULES.isEmpty() ? null : target -> isAllowedByRule(player, target);
        WorkBudget budget = BUDGETS.computeIfAbsent(player.connection, ignored -> new WorkBudget(System.nanoTime()));
        return read(query, new PlayerNbtTargets(player, permitted), permitted, rules, budget, System::nanoTime, player.registryAccess());
    }

    private static boolean isAllowedByRule(@NotNull ServerPlayer player, @NotNull NbtTarget target) {
        for (NbtAccessRule rule : ACCESS_RULES) {
            if (rule.isAllowed(player, target)) return true;
        }
        return false;
    }

    /**
     * @param permitted If the player can read everything.
     * @param rules What else the player can read, or NULL if there are no rules.
     */
    @Nullable
    static ServerValue read(@NotNull NbtQuery query, @NotNull TargetSource targets, boolean permitted, @Nullable AccessCheck rules, @NotNull WorkBudget budget, @NotNull LongSupplier nanoClock, @NotNull HolderLookup.Provider registries) {
        // Nothing in here can cause any work until it is clear that the player is allowed to read something
        if (!isHarmless(query)) return ServerValue.EMPTY;
        boolean self = "entity".equalsIgnoreCase(query.source()) && (query.entitySelector() != null) && targets.isSelf(query.entitySelector());
        if (!self && !permitted && (rules == null)) return ServerValue.EMPTY;
        long start = nanoClock.getAsLong();
        if (!budget.isAvailable(start)) return null;
        try {
            return ServerValue.of(readText(query, targets, self, permitted, rules, registries));
        } catch (CommandSyntaxException ignored) {
            // Nothing special, because players write the texts, and selectors and paths that find nothing end here too. Logging it would let players fill the log of the server.
            return ServerValue.EMPTY;
        } catch (RuntimeException ex) {
            logFailure(ex);
            return ServerValue.EMPTY;
        } finally {
            budget.use(nanoClock.getAsLong() - start);
        }
    }

    @Nullable
    private static String readText(@NotNull NbtQuery query, @NotNull TargetSource targets, boolean self, boolean permitted, @Nullable AccessCheck rules, @NotNull HolderLookup.Provider registries) throws CommandSyntaxException {
        NbtTarget target = self ? targets.getSelf() : targets.find(query);
        if (target == null) return null;
        boolean everything = permitted || ((rules != null) && rules.isAllowed(target));
        if (!everything && !self) return null;
        CompoundTag data = targets.read(target);
        Tag tag = findTag(everything ? data : OwnPlayerData.filter(data), query.path());
        if (tag.sizeInBytes() > MAX_DATA_BYTES) return null;
        String text = toText(tag, query.returnType(), query.scale(), registries);
        return (text.length() <= MAX_ANSWER_LENGTH) ? text : null;
    }

    private static boolean isHarmless(@NotNull NbtQuery query) {
        return isHarmless(query.source()) && isHarmless(query.entitySelector()) && isHarmless(query.blockPosition()) && isHarmless(query.storageId()) && isHarmless(query.path()) && isHarmless(query.returnType());
    }

    private static boolean isHarmless(@Nullable String text) {
        if (text == null) return true;
        if (text.length() > MAX_QUERY_TEXT_LENGTH) return false;
        int brackets = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            // Counts all of them and not only the open ones, because closing brackets in quotes don't close anything, so clients could hide the real depth with them
            if (((c == '{') || (c == '[') || (c == '(')) && (++brackets > MAX_QUERY_BRACKETS)) return false;
        }
        return true;
    }

    private static void logFailure(@NotNull RuntimeException ex) {
        long now = Util.getMillis();
        if (now < nextFailureLogMillis) return;
        nextFailureLogMillis = now + LOG_COOLDOWN_MILLIS;
        LOGGER.error("[PERSEPHONE] Failed to read NBT data for the placeholder of a player!", ex);
    }

    /**
     * @throws CommandSyntaxException If the path is invalid, or if there is nothing at this path.
     */
    @NotNull
    private static Tag findTag(@NotNull CompoundTag data, @Nullable String path) throws CommandSyntaxException {
        if ((path == null) || path.isEmpty()) return data;
        return NbtPathArgument.nbtPath().parse(new StringReader(path)).get(data).getFirst();
    }

    /**
     * Not the same as on the client, where lists and compounds also have a {@code value}.
     */
    @NotNull
    private static String toText(@NotNull Tag tag, @Nullable String returnType, @Nullable Double scale, @NotNull HolderLookup.Provider registries) {
        return switch ((returnType != null) ? returnType.toLowerCase(Locale.ROOT) : "") {
            case "string" -> tag.asString().orElse("");
            case "snbt" -> tag.toString();
            case "json" -> (tag instanceof CompoundTag) ? ComponentConverter.toJson(NbtUtils.toPrettyComponent(tag), registries) : tag.toString();
            default -> (tag instanceof NumericTag number) ? NbtNumbers.format(number, (scale != null) ? scale : 1.0D) : tag.asString().orElse("");
        };
    }

    /**
     * Finds what a query asks for.
     */
    interface TargetSource {

        /**
         * @return If the selector only means the player who asks. Must not parse it, because players without permission can use this.
         */
        boolean isSelf(@NotNull String selector);

        @NotNull
        NbtTarget getSelf();

        /**
         * Must not read any data, because it isn't clear yet if the player is allowed to read the target.
         *
         * @return NULL if there is no such target.
         * @throws CommandSyntaxException If the text in the query is invalid, or if the player isn't allowed to use it.
         */
        @Nullable
        NbtTarget find(@NotNull NbtQuery query) throws CommandSyntaxException;

        @NotNull
        CompoundTag read(@NotNull NbtTarget target);

    }

    @FunctionalInterface
    interface AccessCheck {

        boolean isAllowed(@NotNull NbtTarget target);

    }

}
