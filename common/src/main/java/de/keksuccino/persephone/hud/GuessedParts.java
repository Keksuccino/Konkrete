package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.file.PersephoneDirectories;
import de.keksuccino.persephone.hud.find.FoundPart;
import de.keksuccino.persephone.hud.find.PartFinder;
import de.keksuccino.persephone.hud.trace.TraceMarker;
import de.keksuccino.persephone.hud.trace.TraceNode;
import de.keksuccino.persephone.hud.trace.TraceScope;
import de.keksuccino.persephone.hud.weave.HudWeaving;
import de.keksuccino.persephone.hud.weave.VanillaHudMap;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The parts of mods that don't tell Persephone anything about their HUD. {@link PartFinder} recognizes them by their code, and this brings them into the rest of the HUD.
 */
final class GuessedParts {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String FILE = "hud_parts.json";
    private static final String VANILLA_PREFIX = Identifier.DEFAULT_NAMESPACE + ":";
    /** How far the center of a decoration can be outside of the part that it decorates. */
    private static final float MAX_DECORATION_DISTANCE = 4.0F;

    private static final List<HudPart> VANILLA_PARTS = VanillaHudMap.getParts().stream().map(VanillaHudParts::byPath).toList();
    private static final PartFinder FINDER = new PartFinder(PersephoneDirectories.getDataDirectory().resolve(FILE), GuessedParts::getHost, HudWeaving::needs, Services.PLATFORM::getModVersion);

    /** Parts that have an entry in a HUD file now, by the ID that they had before. */
    private static final Map<Identifier, HudPart> OFFICIAL_PARTS = new LinkedHashMap<>();

    private GuessedParts() {
    }

    static void load() {
        try {
            FINDER.load();
        } catch (IOException ex) {
            LOGGER.error("[PERSEPHONE] Failed to read which parts of the HUD belong to which mod, so the ones without a HUD file could get other IDs now!", ex);
        }
        createKnownParts();
    }

    private static void createKnownParts() {
        FINDER.getKnownParts(Services.PLATFORM::isModLoaded).forEach(GuessedParts::toPart);
    }

    static void save() {
        try {
            FINDER.save();
        } catch (IOException ex) {
            LOGGER.error("[PERSEPHONE] Failed to save which parts of the HUD belong to which mod!", ex);
        }
    }

    /**
     * @return NULL if no mod is involved, or if it's something in a screen.
     */
    @Nullable
    static FoundPart find(@NotNull TraceNode node) {
        return isInHud(node) ? FINDER.find(node) : null;
    }

    /**
     * @return NULL if the part can't exist, because its ID is invalid.
     */
    @Nullable
    static HudPart toPart(@NotNull FoundPart found) {
        Identifier id = Identifier.tryParse(found.getId());
        if (id == null) return null;
        HudPart part = PartRegistry.get(id);
        // The mod could have a HUD file now that uses the same ID for something else
        if (part.exists() && !isGuessed(part)) return part;
        HudPart parent = null;
        if (found.getParent() != null) parent = toPart(found.getParent());
        else if ((found.getParentId() != null) && !part.state.independent) parent = PartRegistry.get(Identifier.parse(found.getParentId()));
        return PartRegistry.create(id, found.isHudLayer() ? HudPart.Origin.HUD_LAYER : HudPart.Origin.GUESSED, parent);
    }

    static void onDraw(@NotNull FoundPart found, @NotNull ScreenRectangle area) {
        // See the method, things outside of the screen have to be left out
        if ((area.right() <= 0) || (area.bottom() <= 0) || (area.left() >= PartState.getScreenWidth()) || (area.top() >= PartState.getScreenHeight())) return;
        found.onDraw(area.left(), area.top(), area.right(), area.bottom());
    }

    private static boolean isGuessed(@NotNull HudPart part) {
        HudPart.Origin origin = part.getOrigin();
        return (origin == HudPart.Origin.GUESSED) || (origin == HudPart.Origin.HUD_LAYER);
    }

    /**
     * Has to get called for every code path that belongs to a part from a HUD file.
     */
    static void onOfficialPart(@NotNull TraceNode node, @NotNull HudPart part) {
        String savedId = FINDER.findSavedId(node);
        Identifier oldId = (savedId != null) ? Identifier.tryParse(savedId) : null;
        // If the old part is more than one now, the first one that gets drawn is most likely the main one
        if ((oldId == null) || (PartRegistry.get(oldId) == part) || (OFFICIAL_PARTS.putIfAbsent(oldId, part) != null)) return;
        PartStorage.onNews();
    }

    /**
     * Gives everything that was made for the old ID of a part to the official one. This has to wait for a while, because the HUD file could leave out some things, and these keep the old ID.
     */
    static void replaceOldIds() {
        OFFICIAL_PARTS.forEach((oldId, part) -> {
            if (PartRegistry.get(oldId).state.wasDrawn()) return;
            LOGGER.info("[PERSEPHONE] The HUD part {} is called {} now, because there is a HUD file for its mod.", oldId, part.getId());
            PartRegistry.rename(oldId, part.getId());
            PartStorage.addRenamed(oldId, part.getId());
        });
        OFFICIAL_PARTS.clear();
    }

    /**
     * Has to get called after everything got drawn.
     *
     * @return True if some code paths belong to other parts now.
     */
    static boolean endFrame(int frame) {
        for (HudPart part : VANILLA_PARTS) if (!part.getChildren().isEmpty()) checkDecorations(part, frame);
        if (!FINDER.endFrame()) return false;
        for (HudPart part : List.copyOf(PartRegistry.getAll())) {
            if (!isGuessed(part)) continue;
            if (!FINDER.isKnown(part.getId().toString())) PartRegistry.remove(part);
            // Without this, a part would still have the size of everything that looked like it belongs to it
            else if (part.state.hasContentIn(frame)) part.state.clearContent();
        }
        // Some of them have other parents now
        createKnownParts();
        PartStorage.onNews();
        return true;
    }

    // ---------------------------------------- Where it is in the code ----------------------------------------

    /**
     * Returns what the code inside of a node belongs to, see {@link PartFinder}.
     */
    @Nullable
    private static String getHost(@NotNull TraceNode node) {
        TraceScope scope = node.getScope();
        if (scope == null) return toVanillaId(VanillaHudMap.findPartOfMethod(node.getMarker().className(), node.getMarker().method()));
        if (!(scope.getContent() instanceof HudHooks.LoaderLayer(Identifier layerId))) return null;
        return layerId.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) ? toVanillaId(VanillaHudMap.getPartOfLayer(layerId.getPath())) : layerId.toString();
    }

    @Nullable
    private static String toVanillaId(@Nullable String partPath) {
        return (partPath != null) ? VANILLA_PREFIX + partPath : null;
    }

    /**
     * Screens get drawn by the same class as the HUD, and use the same way to draw. Only the call that leads to them tells that it's a screen.
     */
    private static boolean isInHud(@NotNull TraceNode node) {
        for (TraceNode n = node; n.getParent() != null; n = n.getParent()) {
            TraceMarker outer = n.getParent().getMarker();
            if (!outer.className().equals(VanillaHudMap.GUI_CLASS) || (outer.kind() != TraceMarker.Kind.VANILLA)) continue;
            // Everything that Minecraft calls there is either the HUD, which has markers, or a screen. Mods can also add own calls.
            return (n.getMarker().kind() == TraceMarker.Kind.VANILLA) || (n.getCallSite() == 0) || (n.getCallSite() > outer.callSites().size());
        }
        return true;
    }

    // ---------------------------------------- Decorations ----------------------------------------

    /**
     * Most mods that draw something while Minecraft draws the hunger bar add something to this bar. But some only use the moment to draw a minimap in the corner, which must not disappear together with the bar.
     */
    private static void checkDecorations(@NotNull HudPart decorated, int frame) {
        String drawingModId = null;
        for (HudPart part : decorated.getChildren()) {
            if (!isGuessed(part) || !part.state.isDrawnIn(frame)) continue;
            if (isNear(part, decorated)) drawingModId = part.getModId();
            else makeIndependent(part);
        }
        // If Minecraft didn't draw it, the mod has its own version of it
        decorated.state.drawingModId = decorated.state.hasContentIn(frame) ? null : drawingModId;
    }

    /**
     * Ends the connection between a part and the one that Minecraft drew around it. That's forever, because a part that belongs to another one only sometimes would confuse everybody.
     */
    static void makeIndependent(@NotNull HudPart part) {
        part.state.independent = true;
        PartRegistry.setParent(part, null);
        PartStorage.onNews();
    }

    private static boolean isNear(@NotNull HudPart part, @NotNull HudPart decorated) {
        // Everything around the hotbar belongs together, and mods often put a new bar above the one that they add it to
        HudPart region = (decorated.getParent() != null) ? decorated.getParent() : decorated;
        // Something small in an effect that covers the whole screen has nothing to do with it
        if (region.isFullscreen() != part.isFullscreen()) return false;
        // The region is smaller while mods replace things in there, so its normal size counts too
        GuiArea area = part.state.getOriginalAreaOrNothing();
        return isNear(area, region.state.getVanillaArea()) || isNear(area, UsualPlaces.getArea(region, PartState.getScreenWidth(), PartState.getScreenHeight()));
    }

    /**
     * @param other NULL if nobody knows where it is, which counts as near
     */
    private static boolean isNear(@NotNull GuiArea area, @Nullable GuiArea other) {
        if (other == null) return true;
        float x = area.x() + (area.width() * 0.5F);
        float y = area.y() + (area.height() * 0.5F);
        return (x >= (other.x() - MAX_DECORATION_DISTANCE)) && (x <= (other.right() + MAX_DECORATION_DISTANCE)) && (y >= (other.y() - MAX_DECORATION_DISTANCE)) && (y <= (other.bottom() + MAX_DECORATION_DISTANCE));
    }

}
