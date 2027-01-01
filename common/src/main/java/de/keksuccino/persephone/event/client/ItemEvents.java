package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.rendering.GuiUtils;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.function.Function;

/**
 * Events about what the player does with items. What other players do never counts.
 */
public final class ItemEvents {

    /**
     * The player picked up an item from the ground. Arrows and tridents that stuck somewhere count too. The data is a copy of the item, and its {@linkplain ItemStack#getCount() count} is how many of them the player got.
     *
     * <p>The server updates the inventory a moment later, so don't expect the item in there yet. It only tells about stacks that completely fit into the inventory, so parts of a stack don't count. For arrows and tridents, the client only
     * knows which item it is, so things like enchantments are missing.</p>
     */
    public static final EventType<ItemStack> PICKED_UP = stackBuilder("item_picked_up").build();

    /**
     * The player dropped an item on purpose: with the key for it, by throwing it out of an inventory, or by emptying a bundle. The data is a copy of the item, and its {@linkplain ItemStack#getCount() count} is how many of them got dropped
     * at once.
     *
     * <p>Items that fall on the ground for another reason don't count, for example because the player died or has no space left in the inventory.</p>
     */
    public static final EventType<ItemStack> DROPPED = stackBuilder("item_dropped").build();

    /**
     * The player finished eating or drinking an item. The data is a copy of it from right before that, always with a count of 1. {@link #USED} already happens when the player starts.
     */
    public static final EventType<ItemStack> CONSUMED = itemBuilder("item_consumed", Function.<ItemStack>identity()).build();

    /**
     * The player used the item in one of their hands, normally with a right-click, and that worked. Examples are placing a block, filling a bucket, feeding an animal, throwing an ender pearl and putting on armor. For things that take
     * some time, like eating or drawing a bow, this happens when the player starts.
     *
     * <p>Clicks that have nothing to do with the item don't count, like opening a door while holding a torch. For entities, every successful click with an item in the hand counts, like for the advancements of the game.</p>
     *
     * <p>This doesn't wait for the server, so a server that protects an area can still undo what the player did.</p>
     */
    public static final EventType<ItemUse> USED = itemBuilder("item_used", ItemUse::item)
            .variable(Parameter.builder("used_on_type", ParameterType.CHOICE).options(Arrays.stream(UseTarget.values()).map(ParameterSyntax::write).toArray(String[]::new)).build(), use -> ParameterSyntax.write(use.target()))
            .variable(Parameter.builder("used_on_entity_key", ParameterType.TEXT).example("minecraft:cow").optional().build(), use -> (use.entity() != null) ? SharedVariables.writeKey(use.entity().getType()) : "")
            .variable(Parameter.builder("used_on_block_key", ParameterType.TEXT).example("minecraft:stone").optional().build(), use -> (use.blockState() != null) ? SharedVariables.writeKey(use.blockState().getBlock()) : "")
            .variable(positionVariable("target_pos_x", "120"), use -> use.writePosition(Direction.Axis.X))
            .variable(positionVariable("target_pos_y", "64"), use -> use.writePosition(Direction.Axis.Y))
            .variable(positionVariable("target_pos_z", "-35"), use -> use.writePosition(Direction.Axis.Z))
            .build();

    /**
     * A tool, a weapon or a piece of armor of the player broke, because it had no durability left.
     */
    public static final EventType<ItemBreak> BROKEN = itemBuilder("item_broken", ItemBreak::item)
            .variable(Parameter.builder("item_type", ParameterType.CHOICE).options("tool", "armor", "other").build(), ItemBreak::writeType)
            .legacyIdentifiers("item_broke")
            .build();

    /**
     * The mouse started to hover an item in an inventory, a chest or any other screen with slots. Also happens if the item under the mouse becomes another one, but not if only its count changes. Empty slots don't count.
     */
    public static final EventType<ItemHover> HOVERED = itemBuilder("item_hovered_in_inventory", ItemHover::item)
            .variable("item_count", ParameterType.INTEGER, hover -> ParameterSyntax.write(hover.item().getCount()))
            .variable("item_display_name_string", ParameterType.TEXT, hover -> ComponentConverter.toPlainText(hover.item().getHoverName()))
            .variable("item_display_name_json", ParameterType.TEXT, hover -> ComponentConverter.toJson(hover.item().getHoverName(), hover.registries()))
            .source(ItemEvents::startHoverDetector)
            .build();

    private ItemEvents() {
    }

    static void registerAll() {
        ClientEvents.register(PICKED_UP, DROPPED, CONSUMED, USED, BROKEN, HOVERED);
    }

    @NotNull
    private static <T> EventType.Builder<T> itemBuilder(@NotNull String id, @NotNull Function<T, ItemStack> item) {
        return ClientEvents.<T>builder(id, Category.PLAYER, Availability.WORLD).variable(SharedVariables.ITEM_KEY, data -> SharedVariables.writeKey(item.apply(data).getItem()));
    }

    @NotNull
    private static EventType.Builder<ItemStack> stackBuilder(@NotNull String id) {
        return itemBuilder(id, Function.<ItemStack>identity()).variable("item_count", ParameterType.INTEGER, item -> ParameterSyntax.write(item.getCount()));
    }

    @NotNull
    private static Parameter positionVariable(@NotNull String name, @NotNull String example) {
        return Parameter.builder(name, ParameterType.DECIMAL).example(example).optional().build();
    }

    @NotNull
    private static Runnable startHoverDetector(@NotNull EventType<ItemHover> event) {
        ItemHoverDetector detector = new ItemHoverDetector();
        // At the start of a frame, so listeners can open another screen or leave the world
        return ClientHooks.FRAME_START.register(() -> {
            Slot slot = GuiUtils.getHoveredSlot();
            ItemStack item = detector.update(slot);
            if ((slot == null) || (item == null)) return;
            ClientLevel level = Minecraft.getInstance().level;
            event.fire(new ItemHover(item, slot, (level != null) ? level.registryAccess() : null));
        })::remove;
    }

    // ---------------------------------------- Data ----------------------------------------

    /**
     * What an item got used on.
     */
    public enum UseTarget {

        BLOCK,
        ENTITY,
        /** The player is still using the item, for example to eat, to block with a shield or to draw a bow. */
        SELF,
        /** Everything that needs no target, like throwing an ender pearl. */
        NONE

    }

    /**
     * @param item A copy of the item from before it got used.
     * @param blockPos Only exists for {@link UseTarget#BLOCK}.
     * @param blockState The block how it was before the click. Only exists for {@link UseTarget#BLOCK}.
     * @param entity The entity itself, which can change or disappear at any time. Only exists for {@link UseTarget#ENTITY}, and for {@link UseTarget#SELF}, where it's the player.
     * @param entityPosition Where the feet of the entity were before the click. Exists if there is an entity.
     */
    public record ItemUse(@NotNull ItemStack item, @NotNull InteractionHand hand, @NotNull UseTarget target, @Nullable BlockPos blockPos, @Nullable BlockState blockState, @Nullable Entity entity, @Nullable Vec3 entityPosition) {

        @NotNull
        static ItemUse onBlock(@NotNull ItemStack item, @NotNull InteractionHand hand, @NotNull BlockPos pos, @NotNull BlockState state) {
            return new ItemUse(item, hand, UseTarget.BLOCK, pos.immutable(), state, null, null);
        }

        @NotNull
        static ItemUse onEntity(@NotNull ItemStack item, @NotNull InteractionHand hand, @NotNull Entity entity, @NotNull Vec3 position) {
            return new ItemUse(item, hand, UseTarget.ENTITY, null, null, entity, position);
        }

        @NotNull
        static ItemUse onPlayer(@NotNull ItemStack item, @NotNull InteractionHand hand, @NotNull Player player) {
            return new ItemUse(item, hand, UseTarget.SELF, null, null, player, player.position());
        }

        @NotNull
        static ItemUse withoutTarget(@NotNull ItemStack item, @NotNull InteractionHand hand) {
            return new ItemUse(item, hand, UseTarget.NONE, null, null, null, null);
        }

        @NotNull
        private String writePosition(@NotNull Direction.Axis axis) {
            if (this.blockPos != null) return ParameterSyntax.write(this.blockPos.get(axis));
            return (this.entityPosition != null) ? ParameterSyntax.write(this.entityPosition.get(axis)) : "";
        }

    }

    /**
     * @param item A copy of the item from right before it broke.
     * @param slot Where the player had the item, so one of the hands or an armor slot.
     */
    public record ItemBreak(@NotNull ItemStack item, @NotNull EquipmentSlot slot) {

        @NotNull
        private String writeType() {
            return switch (this.slot.getType()) {
                case HAND -> "tool";
                case HUMANOID_ARMOR -> "armor";
                default -> "other";
            };
        }

    }

    /**
     * @param item A copy of the item.
     * @param slot The slot itself, which can have another item in it at any time.
     * @param registries What is needed to convert the name of the item to JSON, also after leaving the world. NULL if the screen is open without a world.
     */
    public record ItemHover(@NotNull ItemStack item, @NotNull Slot slot, @Nullable HolderLookup.Provider registries) {
    }

}
