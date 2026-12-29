package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinCreativeModeTabs;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The first tab of the creative inventory that has an item.
 */
public final class ItemCategoryPlaceholder extends WorldPlaceholder {

    private static final String UNKNOWN = "UNKNOWN";
    private static final Parameter ITEM = Parameter.builder("item", ParameterType.LOOKUP).lookup(ParameterLookups.ITEMS).defaultValue("minecraft:stone").build();
    private static final Parameter AS_KEY = SharedParameters.asKey(false);

    private final Map<Item, CreativeModeTab> tabsByItem = new IdentityHashMap<>();
    /** What the content of the tabs depended on when the map got filled. */
    @Nullable
    private CreativeModeTab.ItemDisplayParameters indexedParameters;

    public ItemCategoryPlaceholder() {
        super("item_category", Category.WORLD, "", ITEM, AS_KEY);
    }

    @Override
    @NotNull
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        String itemKey = dps.getValue(ITEM);
        Identifier id = (itemKey != null) ? Identifier.tryParse(itemKey.trim()) : null;
        Item item = (id != null) ? BuiltInRegistries.ITEM.getOptional(id).orElse(null) : null;
        CreativeModeTab tab = (item != null) ? this.findTab(item, player, level) : null;
        if (tab == null) return UNKNOWN;
        if (!dps.getBoolean(AS_KEY)) return tab.getDisplayName().getString();
        Identifier key = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
        return (key != null) ? key.toString() : UNKNOWN;
    }

    @Nullable
    private CreativeModeTab findTab(@NotNull Item item, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        FeatureFlagSet features = player.connection.enabledFeatures();
        // The same condition as in the creative inventory
        boolean operatorItems = player.canUseGameMasterBlocks() && Minecraft.getInstance().options.operatorItemsTab().get();
        RegistryAccess registries = level.registryAccess();
        if ((this.indexedParameters == null) || this.indexedParameters.needsUpdate(features, operatorItems, registries)) {
            fillTabs(features, operatorItems, registries);
            this.indexTabs();
            this.indexedParameters = new CreativeModeTab.ItemDisplayParameters(features, operatorItems, registries);
        }
        return this.tabsByItem.get(item);
    }

    /**
     * The tabs have no items until something fills them, which normally is the creative inventory. It only updates its search if it was the one that had to fill them, so it has to believe
     * that they are outdated. Otherwise, searching in the creative inventory would find nothing.
     */
    private static void fillTabs(@NotNull FeatureFlagSet features, boolean operatorItems, @NotNull RegistryAccess registries) {
        if (CreativeModeTabs.tryRebuildTabContents(features, operatorItems, registries)) AccessorMixinCreativeModeTabs.set_CACHED_PARAMETERS_Persephone(null);
    }

    private void indexTabs() {
        this.tabsByItem.clear();
        for (CreativeModeTab tab : CreativeModeTabs.tabs()) {
            if (tab.getType() != CreativeModeTab.Type.CATEGORY) continue;
            for (ItemStack item : tab.getSearchTabDisplayItems()) this.tabsByItem.putIfAbsent(item.getItem(), tab);
        }
    }

}
