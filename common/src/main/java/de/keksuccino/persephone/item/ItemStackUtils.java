package de.keksuccino.persephone.item;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.keksuccino.persephone.threading.BackgroundTask;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.concurrent.CompletableFuture;

/**
 * Creates item stacks for showing them in GUIs. Unlike {@code new ItemStack(item)}, this also works while no world is loaded, like on the title screen.
 *
 * <pre>{@code
 * ItemStack sword = ItemStackUtils.createDisplayStack(Items.DIAMOND_SWORD);
 * ItemStack enchanted = ItemStackUtils.parse("diamond_sword[enchantments={sharpness:5}]", null);
 * }</pre>
 *
 * <p>Never put stacks that got created without a world into inventories, files or packets, because parts of the item can be missing.</p>
 *
 * <p><b>Only use this class after all mods registered their items</b>, so never in the initializer of a mod. It only loads the data of the items once. Items that get registered later only have their
 * name and their model then, until a world got loaded. See {@link #prepare()} for a good moment.</p>
 */
public final class ItemStackUtils {

    private static final int FALLBACK_STACK_SIZE = 64;

    private ItemStackUtils() {
    }

    /**
     * Creates a stack with a single item for showing it in a GUI, also while no world is loaded.
     *
     * <p>Before a world got loaded for the first time, the first call takes about a quarter of a second. {@link #prepare()} does that work in the background.</p>
     *
     * @return {@link ItemStack#EMPTY} for air.
     */
    @NotNull
    public static ItemStack createDisplayStack(@NotNull Item item) {
        return createDisplayStack(item, 1);
    }

    /**
     * Creates a stack for showing it in a GUI, also while no world is loaded.
     *
     * <p>Before a world got loaded for the first time, the first call takes about a quarter of a second. {@link #prepare()} does that work in the background.</p>
     *
     * @param count The number that the stack shows.
     * @return {@link ItemStack#EMPTY} for air.
     */
    @NotNull
    public static ItemStack createDisplayStack(@NotNull Item item, int count) {
        if (item == Items.AIR) return ItemStack.EMPTY;
        Holder<Item> holder = item.builtInRegistryHolder();
        if (!holder.areComponentsBound()) VanillaItemData.bindComponents();
        if (holder.areComponentsBound()) return new ItemStack(holder, count);
        // Enough to render the item with its normal model and name
        DataComponentPatch components = DataComponentPatch.builder()
                .set(DataComponents.ITEM_NAME, Component.translatable(item.getDescriptionId()))
                .set(DataComponents.ITEM_MODEL, BuiltInRegistries.ITEM.getKey(item))
                .set(DataComponents.MAX_STACK_SIZE, FALLBACK_STACK_SIZE)
                .build();
        return new ItemStack(Holder.direct(item, DataComponentMap.EMPTY), count, components);
    }

    /**
     * Loads everything in the background that is needed for items without a world, so the first item on the title screen doesn't make the game stutter.
     *
     * <p><b>Never call this in the initializer of a mod</b>, but after all mods registered their items. The first {@link de.keksuccino.persephone.lifecycle.ClientHooks#RELOAD_START} is a good
     * moment:</p>
     *
     * <pre>{@code
     * ClientHooks.RELOAD_START.register(ItemStackUtils::prepare);
     * }</pre>
     *
     * <p>The data only gets loaded once, even if that fails. Items that get registered later only have their name and their model until a world got loaded. If mods register items at the same time,
     * the same can happen to all items.</p>
     *
     * @return Completes in a background thread. Also completes normally if something failed, which only gets logged.
     */
    @NotNull
    public static CompletableFuture<Void> prepare() {
        return BackgroundTask.start("Persephone-ItemComponents", () -> {
            VanillaItemData.bindComponents();
            return null;
        });
    }

    /**
     * Reads an item like the {@code /give} command does, for example {@code minecraft:stick[custom_name="Magic Wand",enchantment_glint_override=true]}. The text can't contain a count, so the stack
     * always has a single item.
     *
     * <p>Every call reads the text again, so keep the stack instead of calling this in every frame.</p>
     *
     * @param registries The registries of the current world. If NULL, only vanilla content works for things that worlds can change, like enchantments. Loading that takes about a quarter of a second
     *                   for the first time, which {@link #prepare()} can do before.
     * @throws CommandSyntaxException If the text is invalid or the item doesn't exist. The message tells players what's wrong.
     */
    @NotNull
    public static ItemStack parse(@NotNull String text, @Nullable HolderLookup.Provider registries) throws CommandSyntaxException {
        ItemInput input = parseInput(text, registries);
        ItemStack stack = createDisplayStack(input.item().value());
        stack.applyComponents(input.components());
        return stack;
    }

    /**
     * Adds components to a stack that are written like in the {@code /give} command, for example {@code [custom_name="Magic Wand"]}.
     *
     * @see #parse(String, HolderLookup.Provider)
     */
    public static void applyComponents(@NotNull ItemStack stack, @NotNull String components, @Nullable HolderLookup.Provider registries) throws CommandSyntaxException {
        stack.applyComponents(parseInput(BuiltInRegistries.ITEM.getKey(stack.getItem()) + components.strip(), registries).components());
    }

    @NotNull
    private static ItemInput parseInput(@NotNull String text, @Nullable HolderLookup.Provider registries) throws CommandSyntaxException {
        StringReader reader = new StringReader(text.strip());
        ItemInput input = new ItemParser((registries != null) ? registries : VanillaItemData.getRegistries()).parse(reader);
        if (reader.canRead()) throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().createWithContext(reader);
        return input;
    }

}
