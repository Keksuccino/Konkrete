package de.keksuccino.persephone.placeholder.placeholders.nbt;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.keksuccino.persephone.level.BlockCoordinates;
import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.nbt.NbtNumbers;
import de.keksuccino.persephone.nbt.NbtPaths;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.FreshValuesScope;
import de.keksuccino.persephone.placeholder.placeholders.world.WorldPlaceholder;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.arguments.NbtPathArgument;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueOutput;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * NBT data of an entity or a block, as far as the client knows it. Servers keep a lot of it to themselves, for example the content of chests.
 */
public final class ClientNbtPlaceholder extends WorldPlaceholder {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final int MAX_PARSED_TEXTS = 256;

    // Parsing the same texts every frame would be slow, and would log the errors of invalid ones every time
    private final ParsedTexts<ClientEntitySelector> selectors = new ParsedTexts<>(MAX_PARSED_TEXTS, ClientEntitySelector::parse);
    private final ParsedTexts<BlockCoordinates> positions = new ParsedTexts<>(MAX_PARSED_TEXTS, ClientNbtPlaceholder::parsePosition);
    private final ParsedTexts<NbtPathArgument.NbtPath> paths = new ParsedTexts<>(MAX_PARSED_TEXTS, ClientNbtPlaceholder::parsePath);

    /**
     * Converting an entity with many items to NBT is slow, and texts often show many values of the same one, so it only gets converted once per frame.
     */
    private final Map<Entity, CompoundTag> entitiesOfThisFrame = new IdentityHashMap<>();
    @Nullable
    private ClientHook.Listener frameListener;

    public ClientNbtPlaceholder() {
        super("nbt_data_get", Category.ADVANCED, "", NbtParameters.CLIENT_SOURCE, NbtParameters.ENTITY_SELECTOR, NbtParameters.BLOCK_POSITION, NbtParameters.PATH, NbtParameters.CLIENT_SCALE, NbtParameters.RETURN_TYPE);
    }

    // ---------------------------------------- Parsing ----------------------------------------

    @Nullable
    private static BlockCoordinates parsePosition(@NotNull String text) {
        try {
            return BlockCoordinates.parse(text);
        } catch (IllegalArgumentException ex) {
            LOGGER.error("[PERSEPHONE] Invalid block position in an NBT placeholder: '{}' ({})", text, ex.getMessage());
            return null;
        }
    }

    @Nullable
    private static NbtPathArgument.NbtPath parsePath(@NotNull String text) {
        try {
            return NbtPaths.parse(text);
        } catch (CommandSyntaxException ex) {
            LOGGER.error("[PERSEPHONE] Invalid path in an NBT placeholder: '{}' ({})", text, ex.getMessage());
            return null;
        }
    }

    // ---------------------------------------- Replacing ----------------------------------------

    /**
     * Random selectors like {@code @r} find another entity on every call.
     */
    @Override
    public boolean isEvaluatedPerOccurrence(@NotNull DeserializedPlaceholderString dps) {
        String selector = dps.getValue(NbtParameters.ENTITY_SELECTOR);
        if ((selector == null) || !NbtParameters.ENTITY.equals(dps.tryGetChoice(NbtParameters.CLIENT_SOURCE))) return false;
        ClientEntitySelector parsed = this.selectors.get(selector);
        return (parsed != null) && parsed.isRandom();
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        NbtPathArgument.NbtPath path = parse(dps, NbtParameters.PATH, this.paths);
        if (path == null) return null;
        CompoundTag data = switch (dps.tryGetChoice(NbtParameters.CLIENT_SOURCE)) {
            case NbtParameters.ENTITY -> this.getEntityData(parse(dps, NbtParameters.ENTITY_SELECTOR, this.selectors), player, level);
            case NbtParameters.BLOCK -> getBlockData(parse(dps, NbtParameters.BLOCK_POSITION, this.positions), player, level);
            case null, default -> null;
        };
        if (data == null) return null;
        try {
            return toText(path.get(data).getFirst(), dps, level.registryAccess());
        } catch (CommandSyntaxException ignored) {
            // The data has nothing at this path
            return null;
        }
    }

    @Nullable
    private static <T> T parse(@NotNull DeserializedPlaceholderString dps, @NotNull Parameter parameter, @NotNull ParsedTexts<T> parsedTexts) {
        String text = dps.getValue(parameter);
        return ((text != null) && !text.isEmpty()) ? parsedTexts.get(text) : null;
    }

    @Nullable
    private CompoundTag getEntityData(@Nullable ClientEntitySelector selector, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        Entity entity = (selector != null) ? selector.find(player, level) : null;
        if (entity == null) return null;
        if (this.frameListener == null) this.frameListener = ClientHooks.FRAME_START.register(this.entitiesOfThisFrame::clear);
        // Scripts have to see what they just changed
        if (FreshValuesScope.isActive()) this.entitiesOfThisFrame.remove(entity);
        return this.entitiesOfThisFrame.computeIfAbsent(entity, ClientNbtPlaceholder::readEntity);
    }

    @NotNull
    private static CompoundTag readEntity(@NotNull Entity entity) {
        // Problems only mean that some of the data is missing. They would fill the log, because this runs every frame.
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        entity.saveWithoutId(output);
        return output.buildResult();
    }

    @Nullable
    private static CompoundTag getBlockData(@Nullable BlockCoordinates position, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        BlockEntity block = (position != null) ? level.getBlockEntity(position.resolve(player.position(), player.getRotationVector())) : null;
        return (block != null) ? block.saveWithoutMetadata(level.registryAccess()) : null;
    }

    /**
     * Not the same as on the server, where lists and compounds have no {@code value}.
     */
    @NotNull
    static String toText(@NotNull Tag tag, @NotNull DeserializedPlaceholderString dps, @NotNull HolderLookup.Provider registries) {
        return switch (dps.getChoice(NbtParameters.RETURN_TYPE)) {
            case "string" -> tag.asString().orElse("");
            case "snbt" -> tag.toString();
            case "json" -> (tag instanceof CompoundTag) ? ComponentConverter.toJson(NbtUtils.toPrettyComponent(tag), registries) : toValue(tag, dps);
            default -> toValue(tag, dps);
        };
    }

    @NotNull
    private static String toValue(@NotNull Tag tag, @NotNull DeserializedPlaceholderString dps) {
        if (tag instanceof NumericTag number) {
            return NbtNumbers.format(number, dps.getDouble(NbtParameters.CLIENT_SCALE));
        }
        return (tag instanceof StringTag text) ? text.value() : tag.toString();
    }

}
